package com.example.ui.bot

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.safeCurrentFirebaseUser
import com.example.ui.botapi.BotOidcLinkBinding
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import com.example.ui.botapi.ServerlessWaitlistManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BfServerlessScreen(
    bot: CustomBot,
    onOpenMiniApps: () -> Unit = {}
) {
    val context = LocalContext.current
    val waitlistState by ServerlessWaitlistManager.state.collectAsStateWithLifecycle()
    val botsVersion by BotRegistry.botsVersion.collectAsStateWithLifecycle()

    val ext = remember(bot.id, botsVersion, bot.extendedConfigJson) { bot.readExtendedConfig() }
    val waitlistEntry = remember(bot.id, waitlistState) { waitlistState.entryFor(bot.id) }

    val configuredMiniApps = remember(bot.id, botsVersion, bot.extendedConfigJson, bot.webApps.size) {
        bot.collectAvailableMiniAppTargets()
    }
    val fallbackBotMiniApp = remember(bot.id, bot.name) {
        BotOidcLinkBinding(
            url = "https://t.me/${bot.id}/app",
            targetType = "BOT_MINI_APP",
            miniAppKey = "bot_main_app",
            miniAppTitle = "${bot.name.ifBlank { bot.id }} Mini App",
            miniAppUrl = "https://t.me/${bot.id}/app"
        )
    }
    val selectableMiniApps = remember(configuredMiniApps, fallbackBotMiniApp) {
        configuredMiniApps.ifEmpty { listOf(fallbackBotMiniApp) }
    }

    val boundKey = waitlistEntry?.miniAppKey?.takeIf { it.isNotBlank() }
        ?: ext.serverlessConfig.boundMiniAppKey
    val boundTitle = waitlistEntry?.miniAppTitle?.takeIf { it.isNotBlank() }
        ?: ext.serverlessConfig.boundMiniAppTitle
    val boundUrl = waitlistEntry?.miniAppUrl?.takeIf { it.isNotBlank() }
        ?: ext.serverlessConfig.boundMiniAppUrl

    var selectedTarget by remember(bot.id, selectableMiniApps, boundKey) {
        mutableStateOf(
            selectableMiniApps.firstOrNull {
                it.miniAppKey.equals(boundKey, ignoreCase = true) ||
                    (boundUrl.isNotBlank() && it.miniAppUrl.equals(boundUrl, ignoreCase = true))
            } ?: selectableMiniApps.first()
        )
    }

    val isRegistered = ext.serverlessConfig.waitlistRegistered || waitlistEntry != null
    val isReleased = waitlistState.isReleased

    var showLearnMoreDialog by remember { mutableStateOf(false) }
    var showChangeMiniAppDialog by remember { mutableStateOf(false) }
    var showCancelConfirmDialog by remember { mutableStateOf(false) }
    var miniAppDropdownExpanded by remember { mutableStateOf(false) }

    var codeInput by remember(bot.id, botsVersion) { mutableStateOf(bot.code) }
    var webhookInput by remember(bot.id, botsVersion) { mutableStateOf(bot.webhookUrl.orEmpty()) }
    var libraryInput by remember(bot.id) { mutableStateOf("") }
    var sharedLibraries by remember(bot.id, botsVersion) {
        mutableStateOf(ext.serverlessConfig.sharedLibraries)
    }

    LaunchedEffect(isReleased, isRegistered, bot.code) {
        if (isReleased && isRegistered) {
            codeInput = bot.code
        }
    }

    val descriptionAnnotated = remember {
        buildAnnotatedString {
            append("Run your bot logic in the cloud without hosting a server. Handle updates with JavaScript functions, share code via libraries. ")
            pushStringAnnotation(tag = "learn_more", annotation = "open")
            withStyle(SpanStyle(color = BfPalette.BlueLight, fontWeight = FontWeight.Medium)) {
                append("Learn more >")
            }
            pop()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("serverless_screen"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Telegram BotFather Hero Header
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.Cloud,
                    contentDescription = "Serverless",
                    tint = BfPalette.Blue,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Serverless",
                        color = BfPalette.TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "beta",
                        color = BfPalette.TextSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier.padding(top = 1.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                @Suppress("DEPRECATION")
                ClickableText(
                    text = descriptionAnnotated,
                    style = TextStyle(
                        color = BfPalette.TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .testTag("serverless_learn_more_link"),
                    onClick = { offset ->
                        descriptionAnnotated.getStringAnnotations("learn_more", offset, offset)
                            .firstOrNull()
                            ?.let { showLearnMoreDialog = true }
                    }
                )
            }
        }

        if (!isReleased) {
            if (!isRegistered) {
                // Pre-release: Mini App selector + Apply button
                item {
                    BfCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Привязка к Mini App",
                                color = BfPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Выберите Mini App, для которого сразу после релиза Serverless включится облачный runtime.",
                                color = BfPalette.TextSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )

                            Box(modifier = Modifier.fillMaxWidth()) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .clickable { miniAppDropdownExpanded = true }
                                        .testTag("serverless_miniapp_selector"),
                                    shape = RoundedCornerShape(12.dp),
                                    color = BfPalette.InputBg,
                                    border = BorderStroke(1.dp, BfPalette.Border)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Apps,
                                            contentDescription = null,
                                            tint = BfPalette.BlueLight,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = selectedTarget.miniAppTitle.ifBlank { "Mini App" },
                                                color = BfPalette.TextPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = selectedTarget.miniAppUrl.ifBlank { selectedTarget.url },
                                                color = BfPalette.TextSecondary,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Filled.KeyboardArrowDown,
                                            contentDescription = "Выбрать Mini App",
                                            tint = BfPalette.TextSecondary
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = miniAppDropdownExpanded,
                                    onDismissRequest = { miniAppDropdownExpanded = false },
                                    modifier = Modifier.background(BfPalette.Card)
                                ) {
                                    selectableMiniApps.forEach { target ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(
                                                        text = target.miniAppTitle,
                                                        color = BfPalette.TextPrimary,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                    Text(
                                                        text = target.miniAppUrl.ifBlank { target.url },
                                                        color = BfPalette.TextSecondary,
                                                        fontSize = 11.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            },
                                            onClick = {
                                                selectedTarget = target
                                                miniAppDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            if (configuredMiniApps.isEmpty()) {
                                TextButton(
                                    onClick = onOpenMiniApps,
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(
                                        text = "Настроить или создать Mini App в разделе Mini Apps →",
                                        color = BfPalette.BlueLight,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    val userId = safeCurrentFirebaseUser()?.uid.orEmpty()
                                    ServerlessWaitlistManager.registerWaitlist(
                                        bot = bot,
                                        target = selectedTarget,
                                        fallbackUserId = userId
                                    )
                                    Toast.makeText(
                                        context,
                                        "Заявка подана для «${selectedTarget.miniAppTitle}»",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("serverless_apply_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                            ) {
                                Text(
                                    text = "Подать заявку для Mini App",
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            } else {
                // Pre-release: Registered on waitlist (matches Telegram BotFather screenshot)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("serverless_waitlist_card"),
                            shape = RoundedCornerShape(14.dp),
                            color = BfPalette.Card,
                            border = BorderStroke(0.75.dp, BfPalette.Border)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 15.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "You're on the waitlist",
                                        color = BfPalette.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Normal
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = BfPalette.Blue.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = "Mini App",
                                            color = BfPalette.BlueLight,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                BfDivider()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showChangeMiniAppDialog = true }
                                        .heightIn(min = 52.dp)
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Apps,
                                        contentDescription = null,
                                        tint = BfPalette.BlueLight,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = boundTitle.ifBlank { selectedTarget.miniAppTitle },
                                            color = BfPalette.TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val displayUrl = boundUrl.ifBlank { selectedTarget.miniAppUrl }
                                        if (displayUrl.isNotBlank()) {
                                            Text(
                                                text = displayUrl,
                                                color = BfPalette.TextSecondary,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Изменить",
                                        color = BfPalette.BlueLight,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        Text(
                            text = "Access is granted gradually. We'll notify you as soon as you're in.",
                            color = BfPalette.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        Text(
                            text = "Все пользователи с зарегистрированной заявкой получат Serverless мгновенно после официального релиза функции.",
                            color = BfPalette.TextSecondary.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onOpenMiniApps,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Открыть Mini Apps", color = BfPalette.BlueLight, fontSize = 13.sp)
                            }
                            TextButton(
                                onClick = { showCancelConfirmDialog = true },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("serverless_cancel_waitlist_button")
                            ) {
                                Text("Отозвать заявку", color = BfPalette.Red, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        } else {
            // Post-release: Instant unlocked Serverless runtime + editor
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("serverless_released_banner"),
                    shape = RoundedCornerShape(16.dp),
                    color = BfPalette.Green.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, BfPalette.Green.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(BfPalette.Green.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (ext.serverlessConfig.autoActivatedOnRelease) Icons.Filled.Bolt else Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = BfPalette.Green,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (ext.serverlessConfig.autoActivatedOnRelease) {
                                    "Serverless активирован по заявке"
                                } else {
                                    "Serverless доступен для работы"
                                },
                                color = BfPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            val activatedAtText = remember(ext.serverlessConfig.instantActivatedAt) {
                                if (ext.serverlessConfig.instantActivatedAt > 0L) {
                                    val fmt = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())
                                    " • выдан мгновенно ${fmt.format(Date(ext.serverlessConfig.instantActivatedAt))}"
                                } else {
                                    ""
                                }
                            }
                            Text(
                                text = "Mini App: ${boundTitle.ifBlank { selectedTarget.miniAppTitle }}$activatedAtText",
                                color = BfPalette.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            if (!isRegistered && !ext.serverlessEnabled) {
                item {
                    BfCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Подключить Mini App к Serverless",
                                color = BfPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Button(
                                onClick = {
                                    val userId = safeCurrentFirebaseUser()?.uid.orEmpty()
                                    ServerlessWaitlistManager.registerWaitlist(
                                        bot = bot,
                                        target = selectedTarget,
                                        fallbackUserId = userId
                                    )
                                    Toast.makeText(context, "Serverless подключён", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("serverless_apply_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                            ) {
                                Text("Активировать для ${selectedTarget.miniAppTitle}", color = Color.White)
                            }
                        }
                    }
                }
            } else {
                item {
                    BfCard {
                        BfToggleRow(
                            title = "Enable Serverless Runtime",
                            subtitle = "JavaScript (ES2023) • ${boundTitle.ifBlank { selectedTarget.miniAppTitle }}",
                            checked = ext.serverlessEnabled,
                            onCheckedChange = { enabled ->
                                BotRegistry.updateCustomBot(bot.id) { target ->
                                    val cur = target.readExtendedConfig()
                                    target.writeExtendedConfig(cur.copy(serverlessEnabled = enabled))
                                }
                            }
                        )
                        BfDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showChangeMiniAppDialog = true }
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Apps,
                                contentDescription = null,
                                tint = BfPalette.BlueLight,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Привязанный Mini App",
                                    color = BfPalette.TextSecondary,
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = boundTitle.ifBlank { selectedTarget.miniAppTitle },
                                    color = BfPalette.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Text("Сменить", color = BfPalette.BlueLight, fontSize = 13.sp)
                        }
                        BfDivider()
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BfOutlinedField(
                                value = webhookInput,
                                onValueChange = { webhookInput = it },
                                label = "Webhook / Cloud Trigger Endpoint",
                                placeholder = "https://..."
                            )
                            BfOutlinedField(
                                value = codeInput,
                                onValueChange = { codeInput = it },
                                label = "JavaScript Cloud Function",
                                singleLine = false,
                                minLines = 6
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BfOutlinedField(
                                    value = libraryInput,
                                    onValueChange = { libraryInput = it },
                                    label = "Shared Library",
                                    placeholder = "@kuotex/miniapp-sdk",
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = {
                                        val cleanLib = libraryInput.trim()
                                        if (cleanLib.isNotBlank() && cleanLib !in sharedLibraries) {
                                            sharedLibraries = sharedLibraries + cleanLib
                                            libraryInput = ""
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, BfPalette.Blue.copy(alpha = 0.5f))
                                ) {
                                    Text("Добавить", color = BfPalette.BlueLight, fontSize = 13.sp)
                                }
                            }
                            if (sharedLibraries.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    sharedLibraries.forEach { lib ->
                                        InputChip(
                                            selected = true,
                                            onClick = { sharedLibraries = sharedLibraries - lib },
                                            label = { Text(lib, fontSize = 12.sp) },
                                            trailingIcon = {
                                                Icon(
                                                    Icons.Filled.Close,
                                                    contentDescription = "Удалить библиотеку",
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            },
                                            colors = InputChipDefaults.inputChipColors(
                                                selectedContainerColor = BfPalette.Blue.copy(alpha = 0.18f),
                                                selectedLabelColor = BfPalette.TextPrimary,
                                                selectedTrailingIconColor = BfPalette.TextSecondary
                                            )
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = {
                                    BotRegistry.updateCustomBot(bot.id) { target ->
                                        target.code = codeInput
                                        target.webhookUrl = webhookInput.trim().ifBlank { null }
                                        val cur = target.readExtendedConfig()
                                        target.writeExtendedConfig(
                                            cur.copy(
                                                serverlessEnabled = true,
                                                serverlessConfig = cur.serverlessConfig.copy(
                                                    sharedLibraries = sharedLibraries
                                                )
                                            )
                                        )
                                    }
                                    Toast.makeText(context, "Cloud-функция развёрнута", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("serverless_deploy_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                            ) {
                                Text("Deploy Handler", color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLearnMoreDialog) {
        BfServerlessLearnMoreDialog(onDismiss = { showLearnMoreDialog = false })
    }

    if (showChangeMiniAppDialog) {
        BfServerlessMiniAppPickerDialog(
            targets = selectableMiniApps,
            currentKey = boundKey,
            onSelect = { chosen ->
                selectedTarget = chosen
                ServerlessWaitlistManager.updateBoundMiniApp(bot, chosen)
                showChangeMiniAppDialog = false
                Toast.makeText(context, "Mini App обновлён: ${chosen.miniAppTitle}", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showChangeMiniAppDialog = false }
        )
    }

    if (showCancelConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showCancelConfirmDialog = false },
            containerColor = BfPalette.Card,
            title = { Text("Отозвать заявку?", color = BfPalette.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Если отозвать заявку, вы не получите автоматический мгновенный доступ к Serverless сразу после релиза.",
                    color = BfPalette.TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    ServerlessWaitlistManager.cancelWaitlist(bot.id)
                    showCancelConfirmDialog = false
                    Toast.makeText(context, "Заявка отозвана", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Отозвать", color = BfPalette.Red, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirmDialog = false }) {
                    Text("Оставить", color = BfPalette.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun BfServerlessLearnMoreDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BfPalette.Card,
        title = {
            Text(
                text = "Serverless (beta)",
                color = BfPalette.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = "Serverless запускает обработчики обновлений бота и Mini Apps в облаке без собственного сервера: используйте JavaScript-функции и подключайте общие библиотеки.\n\nПодайте заявку с привязкой к нужному Mini App — как только Serverless выйдет, доступ откроется для всех зарегистрированных заявок мгновенно.",
                color = BfPalette.TextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Понятно", color = BfPalette.BlueLight)
            }
        }
    )
}

@Composable
private fun BfServerlessMiniAppPickerDialog(
    targets: List<BotOidcLinkBinding>,
    currentKey: String,
    onSelect: (BotOidcLinkBinding) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BfPalette.Card,
        title = {
            Text(
                text = "Выберите Mini App",
                color = BfPalette.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                targets.forEach { target ->
                    val isSelected = target.miniAppKey.equals(currentKey, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(target) }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onSelect(target) },
                            colors = RadioButtonDefaults.colors(selectedColor = BfPalette.BlueLight)
                        )
                        Spacer(Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = target.miniAppTitle,
                                color = BfPalette.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = target.miniAppUrl.ifBlank { target.url },
                                color = BfPalette.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть", color = BfPalette.TextSecondary)
            }
        }
    )
}
