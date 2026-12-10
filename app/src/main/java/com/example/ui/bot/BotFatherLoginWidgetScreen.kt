package com.example.ui.bot

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotNativeAndroidApp
import com.example.ui.botapi.BotNativeIosApp
import com.example.ui.botapi.BotOidcLinkBinding
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot

private data class MiniAppBindRequest(
    val isOrigin: Boolean,
    val rowIndex: Int? // null = append new row
)

@Composable
fun BfLoginWidgetScreen(
    bot: CustomBot,
    onLaunchMiniApp: (botId: String, url: String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val initialOidc = remember(bot.id) { bot.ensureOidcConfig() }
    val availableMiniApps = remember(bot.id, bot.extendedConfigJson, bot.webApps.size) {
        bot.collectAvailableMiniAppTargets()
    }

    var clientId by remember(bot.id) { mutableStateOf(initialOidc.clientId) }
    var clientSecret by remember(bot.id) { mutableStateOf(initialOidc.clientSecret) }
    var secretRevealed by remember(bot.id) { mutableStateOf(false) }
    var signingAlgorithm by remember(bot.id) { mutableStateOf(initialOidc.signingAlgorithm) }

    val redirectUris = remember(bot.id) {
        mutableStateListOf<String>().apply { addAll(initialOidc.redirectUris) }
    }
    val trustedOrigins = remember(bot.id) {
        mutableStateListOf<String>().apply { addAll(initialOidc.trustedOrigins) }
    }
    val linkBindings = remember(bot.id) {
        mutableStateListOf<BotOidcLinkBinding>().apply { addAll(initialOidc.boundMiniAppBindings) }
    }
    val androidApps = remember(bot.id) {
        mutableStateListOf<BotNativeAndroidApp>().apply { addAll(initialOidc.nativeAndroidApps) }
    }
    val iosApps = remember(bot.id) {
        mutableStateListOf<BotNativeIosApp>().apply { addAll(initialOidc.nativeIosApps) }
    }

    var showSecretDialog by remember { mutableStateOf(false) }
    var showDocsDialog by remember { mutableStateOf(false) }
    var showAlgInfoDialog by remember { mutableStateOf(false) }
    var nativeMenuExpanded by remember { mutableStateOf(false) }
    var algMenuExpanded by remember { mutableStateOf(false) }
    var bindRequest by remember { mutableStateOf<MiniAppBindRequest?>(null) }
    var debouncedPersistTick by remember(bot.id) { mutableIntStateOf(0) }
    var hasPendingDirty by remember(bot.id) { mutableStateOf(false) }

    fun persistOidc(
        nextClientId: String = clientId,
        nextSecret: String = clientSecret,
        nextAlgorithm: String = signingAlgorithm
    ) {
        val cleanRedirects = redirectUris.toList()
        val cleanOrigins = trustedOrigins.toList()
        val activeUrls = (cleanRedirects + cleanOrigins).map { it.trim() }.filter { it.isNotBlank() }.toSet()
        val cleanBindings = linkBindings.filter { it.url.trim() in activeUrls || it.url.isBlank() }
        val cleanAndroid = androidApps.toList()
        val cleanIos = iosApps.toList()

        BotRegistry.updateCustomBot(bot.id) { target ->
            if (target.numericId <= 0L) {
                nextClientId.toLongOrNull()?.let { target.numericId = it }
            }
            val derivedDomain = (cleanOrigins + cleanRedirects)
                .firstNotNullOfOrNull { BotFatherProtocol.normalizeDomain(it) }
            if (derivedDomain != null) {
                target.domain = derivedDomain
            }
            val currentExt = target.readExtendedConfig()
            val nextOidc = currentExt.oidcConfig.copy(
                enabled = true,
                clientId = nextClientId,
                clientSecret = nextSecret,
                redirectUris = cleanRedirects,
                trustedOrigins = cleanOrigins,
                androidPackage = cleanAndroid.firstOrNull()?.packageName.orEmpty(),
                androidSha256 = cleanAndroid.firstOrNull()?.sha256Fingerprint.orEmpty(),
                iosTeamId = cleanIos.firstOrNull()?.teamId.orEmpty(),
                iosBundleId = cleanIos.firstOrNull()?.bundleId.orEmpty(),
                nativeAndroidApps = cleanAndroid,
                nativeIosApps = cleanIos,
                boundMiniAppBindings = cleanBindings,
                signingAlgorithm = nextAlgorithm
            )
            target.writeExtendedConfig(currentExt.copy(oidcConfig = nextOidc))
        }
        hasPendingDirty = false
    }

    fun scheduleDebouncedPersist() {
        hasPendingDirty = true
        debouncedPersistTick++
    }

    LaunchedEffect(debouncedPersistTick) {
        if (debouncedPersistTick > 0) {
            delay(350)
            persistOidc()
        }
    }

    DisposableEffect(bot.id) {
        onDispose {
            if (hasPendingDirty) {
                persistOidc()
            }
        }
    }

    LaunchedEffect(bot.id) {
        val raw = bot.readExtendedConfig().oidcConfig
        if (raw.clientId != initialOidc.clientId || raw.clientSecret != initialOidc.clientSecret || !raw.enabled) {
            persistOidc()
        }
    }

    fun applyMiniAppSelection(req: MiniAppBindRequest, target: BotOidcLinkBinding) {
        val resolvedUrl = if (req.isOrigin) {
            BotFatherProtocol.extractOrigin(target.miniAppUrl) ?: target.miniAppUrl
        } else {
            target.miniAppUrl
        }
        if (req.isOrigin) {
            val idx = req.rowIndex
            if (idx != null && idx in trustedOrigins.indices) {
                trustedOrigins[idx] = resolvedUrl
            } else if (resolvedUrl !in trustedOrigins) {
                trustedOrigins.add(resolvedUrl)
            }
        } else {
            val idx = req.rowIndex
            if (idx != null && idx in redirectUris.indices) {
                redirectUris[idx] = resolvedUrl
            } else if (resolvedUrl !in redirectUris) {
                redirectUris.add(resolvedUrl)
            }
            val origin = BotFatherProtocol.extractOrigin(resolvedUrl)
            if (origin != null && trustedOrigins.none { it.equals(origin, ignoreCase = true) }) {
                trustedOrigins.add(origin)
            }
        }
        linkBindings.removeAll { it.url.equals(resolvedUrl, ignoreCase = true) }
        linkBindings.add(target.copy(url = resolvedUrl))
        persistOidc()
        Toast.makeText(context, "Привязано к «${target.miniAppTitle}»", Toast.LENGTH_SHORT).show()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("login_widget_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Filled.Key,
                    contentDescription = "Login Widget",
                    tint = BfPalette.BlueLight,
                    modifier = Modifier
                        .size(54.dp)
                        .rotate(-45f)
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Login Widget",
                    color = BfPalette.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Allow users to log in to your website or app\nwith their Telegram account.",
                    color = BfPalette.TextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Client ID", color = BfPalette.TextSecondary, fontSize = 12.sp)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = clientId,
                                color = BfPalette.TextPrimary,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(clientId))
                                Toast.makeText(context, "Client ID скопирован", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.testTag("login_widget_copy_client_id")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Скопировать Client ID", tint = BfPalette.BlueLight, modifier = Modifier.size(20.dp))
                        }
                    }

                    BfDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Client Secret", color = BfPalette.TextSecondary, fontSize = 12.sp)
                                if (!bot.oauthToken.isNullOrBlank() && clientSecret == bot.oauthToken) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = BfPalette.Blue.copy(alpha = 0.2f)
                                    ) {
                                        Text(
                                            text = "Bot Token",
                                            color = BfPalette.BlueLight,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            BfSpoilerSecretBox(
                                secret = clientSecret,
                                revealed = secretRevealed,
                                animateParticles = !nativeMenuExpanded && !algMenuExpanded && !showSecretDialog && !showDocsDialog && !showAlgInfoDialog && bindRequest == null,
                                onToggle = { secretRevealed = !secretRevealed },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        IconButton(
                            onClick = { showSecretDialog = true },
                            modifier = Modifier.testTag("login_widget_change_secret_token")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = "Сменить токен в Client Secret", tint = BfPalette.TextSecondary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(clientSecret))
                                Toast.makeText(context, "Client Secret скопирован", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.testTag("login_widget_copy_client_secret")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Скопировать Client Secret", tint = BfPalette.BlueLight, modifier = Modifier.size(20.dp))
                        }
                    }
                }

                Column(
                    modifier = Modifier.padding(horizontal = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = BfPalette.Red, fontWeight = FontWeight.Medium)) {
                                append("Revoke")
                            }
                            withStyle(SpanStyle(color = BfPalette.TextSecondary)) {
                                append(" to generate new secret.")
                            }
                        },
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clickable { showSecretDialog = true }
                            .padding(vertical = 2.dp)
                            .testTag("login_widget_revoke_button")
                    )

                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = BfPalette.TextSecondary)) {
                                append("Find details about the Telegram Login Library / OpenID Connect in the documentation. ")
                            }
                            withStyle(SpanStyle(color = BfPalette.BlueLight, fontWeight = FontWeight.Medium)) {
                                append("Read more >")
                            }
                        },
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier
                            .clickable { showDocsDialog = true }
                            .padding(vertical = 2.dp)
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfLinkSectionHeader(
                    title = "Redirect URIs",
                    miniAppCount = availableMiniApps.size,
                    onBindFromMiniApp = { bindRequest = MiniAppBindRequest(isOrigin = false, rowIndex = null) }
                )
                BfCard {
                    redirectUris.forEachIndexed { index, uri ->
                        val binding = linkBindings.firstOrNull {
                            it.url.equals(uri.trim(), ignoreCase = true) && it.miniAppTitle.isNotBlank()
                        }
                        BfEditableLinkRow(
                            value = uri,
                            placeholder = "Enter URL",
                            binding = binding,
                            onValueChange = { next ->
                                val old = redirectUris[index]
                                redirectUris[index] = next
                                if (!old.equals(next, ignoreCase = true)) {
                                    linkBindings.removeAll { it.url.equals(old.trim(), ignoreCase = true) }
                                }
                                scheduleDebouncedPersist()
                            },
                            onPickMiniApp = { bindRequest = MiniAppBindRequest(isOrigin = false, rowIndex = index) },
                            onLaunchMiniApp = { appUrl -> onLaunchMiniApp(bot.id, appUrl) },
                            onRemove = {
                                val removed = redirectUris.removeAt(index)
                                linkBindings.removeAll { it.url.equals(removed.trim(), ignoreCase = true) }
                                persistOidc()
                            },
                            bindTestTag = "login_widget_bind_redirect_$index",
                            removeTestTag = "login_widget_remove_redirect_$index"
                        )
                        BfDivider()
                    }
                    BfAddActionRow(
                        label = "Add a Redirect URI",
                        testTag = "login_widget_add_redirect_uri",
                        onClick = {
                            redirectUris.add("")
                            persistOidc()
                        }
                    )
                }
                Text(
                    text = "Where users are sent after authorization. Must match exactly.",
                    color = BfPalette.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfLinkSectionHeader(
                    title = "Trusted Origins",
                    miniAppCount = availableMiniApps.size,
                    onBindFromMiniApp = { bindRequest = MiniAppBindRequest(isOrigin = true, rowIndex = null) }
                )
                BfCard {
                    trustedOrigins.forEachIndexed { index, origin ->
                        val binding = linkBindings.firstOrNull {
                            it.url.equals(origin.trim(), ignoreCase = true) && it.miniAppTitle.isNotBlank()
                        }
                        BfEditableLinkRow(
                            value = origin,
                            placeholder = "Enter URL",
                            binding = binding,
                            onValueChange = { next ->
                                val old = trustedOrigins[index]
                                trustedOrigins[index] = next
                                if (!old.equals(next, ignoreCase = true)) {
                                    linkBindings.removeAll { it.url.equals(old.trim(), ignoreCase = true) }
                                }
                                scheduleDebouncedPersist()
                            },
                            onPickMiniApp = { bindRequest = MiniAppBindRequest(isOrigin = true, rowIndex = index) },
                            onLaunchMiniApp = { appUrl -> onLaunchMiniApp(bot.id, appUrl) },
                            onRemove = {
                                val removed = trustedOrigins.removeAt(index)
                                linkBindings.removeAll { it.url.equals(removed.trim(), ignoreCase = true) }
                                persistOidc()
                            },
                            bindTestTag = "login_widget_bind_origin_$index",
                            removeTestTag = "login_widget_remove_origin_$index"
                        )
                        BfDivider()
                    }
                    BfAddActionRow(
                        label = "Add a Trusted Origin",
                        testTag = "login_widget_add_trusted_origin",
                        onClick = {
                            trustedOrigins.add("")
                            persistOidc()
                        }
                    )
                }
                Text(
                    text = "Allowed origins for cross-origin token requests.",
                    color = BfPalette.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BfSectionHeader("Native Login")

                androidApps.forEachIndexed { index, app ->
                    BfCard {
                        BfNativePlatformChipRow(
                            icon = Icons.Filled.Android,
                            iconBg = Color(0xFF68C952),
                            label = "Android",
                            onRemove = {
                                androidApps.removeAt(index)
                                persistOidc()
                            }
                        )
                        BfDivider()
                        BfBareInputRow(
                            value = app.packageName,
                            placeholder = "Package Name",
                            onValueChange = { next ->
                                androidApps[index] = app.copy(packageName = next)
                                scheduleDebouncedPersist()
                            }
                        )
                        BfDivider()
                        BfBareInputRow(
                            value = app.sha256Fingerprint,
                            placeholder = "SHA-256 Fingerprint",
                            onValueChange = { next ->
                                androidApps[index] = app.copy(sha256Fingerprint = next)
                                scheduleDebouncedPersist()
                            }
                        )
                    }
                }

                iosApps.forEachIndexed { index, app ->
                    BfCard {
                        BfNativePlatformChipRow(
                            icon = Icons.Filled.PhoneIphone,
                            iconBg = BfPalette.BlueLight,
                            label = "iOS",
                            onRemove = {
                                iosApps.removeAt(index)
                                persistOidc()
                            }
                        )
                        BfDivider()
                        BfBareInputRow(
                            value = app.teamId,
                            placeholder = "Team ID",
                            onValueChange = { next ->
                                iosApps[index] = app.copy(teamId = next)
                                scheduleDebouncedPersist()
                            }
                        )
                        BfDivider()
                        BfBareInputRow(
                            value = app.bundleId,
                            placeholder = "Bundle ID",
                            onValueChange = { next ->
                                iosApps[index] = app.copy(bundleId = next)
                                scheduleDebouncedPersist()
                            }
                        )
                    }
                }

                Box {
                    BfCard {
                        BfAddActionRow(
                            label = "Add a Native App",
                            testTag = "login_widget_add_native_app",
                            onClick = { nativeMenuExpanded = true }
                        )
                    }
                    DropdownMenu(
                        expanded = nativeMenuExpanded,
                        onDismissRequest = { nativeMenuExpanded = false },
                        containerColor = BfPalette.HeaderPill
                    ) {
                        DropdownMenuItem(
                            text = { Text("Android", color = BfPalette.TextPrimary, fontSize = 15.sp) },
                            onClick = {
                                nativeMenuExpanded = false
                                scope.launch {
                                    delay(150)
                                    androidApps.add(BotNativeAndroidApp())
                                    persistOidc()
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("iOS", color = BfPalette.TextPrimary, fontSize = 15.sp) },
                            onClick = {
                                nativeMenuExpanded = false
                                scope.launch {
                                    delay(150)
                                    iosApps.add(BotNativeIosApp())
                                    persistOidc()
                                }
                            }
                        )
                    }
                }

                Text(
                    text = "Register native apps to enable Telegram Login via deep links without a browser redirect.",
                    color = BfPalette.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("Advanced")
                Box {
                    BfCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable { algMenuExpanded = true }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("login_widget_signing_algorithm"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Signing Algorithm", color = BfPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(
                                text = if (signingAlgorithm == "RS256") "RS256 (Default)" else signingAlgorithm,
                                color = BfPalette.TextSecondary,
                                fontSize = 15.sp
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = algMenuExpanded,
                        onDismissRequest = { algMenuExpanded = false },
                        containerColor = BfPalette.HeaderPill
                    ) {
                        listOf(
                            "RS256" to "RS256 (Default)",
                            "ES256" to "ES256",
                            "EdDSA" to "EdDSA",
                            "ES256K" to "ES256K"
                        ).forEach { (algValue, label) ->
                            DropdownMenuItem(
                                text = { Text(label, color = BfPalette.TextPrimary, fontSize = 15.sp) },
                                trailingIcon = if (signingAlgorithm == algValue) {
                                    { Icon(Icons.Filled.Check, contentDescription = null, tint = BfPalette.BlueLight, modifier = Modifier.size(18.dp)) }
                                } else null,
                                onClick = {
                                    algMenuExpanded = false
                                    signingAlgorithm = algValue
                                    scope.launch {
                                        delay(140)
                                        persistOidc(nextAlgorithm = algValue)
                                    }
                                }
                            )
                        }
                    }
                }

                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = BfPalette.TextSecondary)) {
                            append("The cryptographic algorithm used to sign ID tokens. ")
                        }
                        withStyle(SpanStyle(color = BfPalette.BlueLight, fontWeight = FontWeight.Medium)) {
                            append("Read more >")
                        }
                    },
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier
                        .clickable { showAlgInfoDialog = true }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showSecretDialog) {
        BfClientSecretActionDialog(
            currentBotToken = bot.oauthToken,
            currentSecret = clientSecret,
            onDismiss = { showSecretDialog = false },
            onGenerateNewSecret = {
                val next = BotFatherProtocol.generateClientSecret()
                clientSecret = next
                secretRevealed = true
                persistOidc(nextSecret = next)
                showSecretDialog = false
                Toast.makeText(context, "Новый Client Secret сгенерирован", Toast.LENGTH_SHORT).show()
            },
            onRotateBotTokenIntoSecret = {
                val numId = clientId.toLongOrNull()
                    ?: if (bot.numericId > 0L) bot.numericId else BotFatherProtocol.generateBotId()
                val nextToken = BotFatherProtocol.generateTelegramToken(numId)
                BotRegistry.updateCustomBot(bot.id) {
                    it.numericId = numId
                    it.oauthToken = nextToken
                }
                clientId = numId.toString()
                clientSecret = nextToken
                secretRevealed = true
                persistOidc(nextClientId = numId.toString(), nextSecret = nextToken)
                showSecretDialog = false
                Toast.makeText(context, "Токен бота обновлён и установлен в Client Secret", Toast.LENGTH_SHORT).show()
            },
            onApplyCustomSecret = { customValue ->
                clientSecret = customValue
                secretRevealed = true
                persistOidc(nextSecret = customValue)
                showSecretDialog = false
                Toast.makeText(context, "Client Secret обновлён", Toast.LENGTH_SHORT).show()
            }
        )
    }

    bindRequest?.let { req ->
        BfMiniAppLinkPickerDialog(
            title = if (req.isOrigin) "Origin из Mini App" else "Привязать к Mini App",
            targets = availableMiniApps,
            forOrigin = req.isOrigin,
            onDismiss = { bindRequest = null },
            onSelect = { target ->
                applyMiniAppSelection(req, target)
                bindRequest = null
            }
        )
    }

    if (showDocsDialog) {
        BfOidcDocsDialog(
            clientId = clientId,
            signingAlgorithm = signingAlgorithm,
            onDismiss = { showDocsDialog = false }
        )
    }

    if (showAlgInfoDialog) {
        BfSigningAlgInfoDialog(
            currentAlgorithm = signingAlgorithm,
            onDismiss = { showAlgInfoDialog = false }
        )
    }
}

@Composable
private fun BfLinkSectionHeader(
    title: String,
    miniAppCount: Int,
    onBindFromMiniApp: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = BfPalette.TextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )
        Surface(
            shape = CircleShape,
            color = BfPalette.HeaderPill,
            border = BorderStroke(0.75.dp, BfPalette.Border),
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onBindFromMiniApp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Filled.Apps, contentDescription = null, tint = BfPalette.BlueLight, modifier = Modifier.size(14.dp))
                Text(
                    text = if (miniAppCount > 0) "Mini App ($miniAppCount)" else "Mini App",
                    color = BfPalette.BlueLight,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun BfEditableLinkRow(
    value: String,
    placeholder: String,
    binding: BotOidcLinkBinding?,
    onValueChange: (String) -> Unit,
    onPickMiniApp: () -> Unit,
    onLaunchMiniApp: (String) -> Unit,
    onRemove: () -> Unit,
    bindTestTag: String,
    removeTestTag: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f).padding(vertical = 12.dp)) {
                if (value.isEmpty()) {
                    Text(placeholder, color = BfPalette.TextSecondary, fontSize = 15.sp)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(color = BfPalette.TextPrimary, fontSize = 15.sp),
                    cursorBrush = SolidColor(BfPalette.BlueLight),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            IconButton(
                onClick = onPickMiniApp,
                modifier = Modifier.testTag(bindTestTag)
            ) {
                Icon(
                    imageVector = Icons.Filled.Link,
                    contentDescription = "Привязать Mini App",
                    tint = if (binding != null) BfPalette.Green else BfPalette.BlueLight,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.testTag(removeTestTag)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Удалить ссылку",
                    tint = BfPalette.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (binding != null) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = BfPalette.Blue.copy(alpha = 0.14f),
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        val targetUrl = binding.miniAppUrl
                        if (targetUrl.isNotBlank()) onLaunchMiniApp(targetUrl) else onPickMiniApp()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Filled.Apps, contentDescription = null, tint = BfPalette.BlueLight, modifier = Modifier.size(13.dp))
                    Text(
                        text = "Mini App: ${binding.miniAppTitle}",
                        color = BfPalette.BlueLight,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun BfAddActionRow(
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.AddCircleOutline,
            contentDescription = null,
            tint = BfPalette.BlueLight,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            color = BfPalette.BlueLight,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun BfNativePlatformChipRow(
    icon: ImageVector,
    iconBg: Color,
    label: String,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = BfPalette.HeaderPill,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onRemove)
        ) {
            Row(
                modifier = Modifier.padding(start = 6.dp, end = 10.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(iconBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                }
                Text(label, color = BfPalette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Icon(Icons.Filled.Close, contentDescription = "Удалить $label", tint = BfPalette.TextSecondary, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun BfBareInputRow(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = BfPalette.TextSecondary, fontSize = 15.sp)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = BfPalette.TextPrimary, fontSize = 15.sp),
            cursorBrush = SolidColor(BfPalette.BlueLight),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
