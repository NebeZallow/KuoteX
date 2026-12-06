package com.example.ui.bot

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.BotWebApp
import com.example.ui.botapi.CustomBot

@Composable
fun BfMiniAppsScreen(
    bot: CustomBot,
    onCreateInternalApp: () -> Unit,
    onEditInternalApp: (String) -> Unit,
    onOpenLaunchScreenEditor: () -> Unit,
    onLaunchMiniApp: (botId: String, url: String) -> Unit
) {
    val context = LocalContext.current
    val ext = remember(bot.id, bot.extendedConfigJson) { bot.readExtendedConfig() }
    var menuEnabled by remember(bot.id, bot.menuButtonUrl) { mutableStateOf(!bot.menuButtonUrl.isNullOrBlank()) }
    var menuText by remember(bot.id, bot.menuButtonText) { mutableStateOf(bot.menuButtonText?.takeIf { it.isNotBlank() } ?: "Open") }
    var menuUrl by remember(bot.id, bot.menuButtonUrl) { mutableStateOf(bot.menuButtonUrl.orEmpty()) }
    var showExternalAppDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("Menu Button")
                BfCard {
                    BfToggleRow(
                        title = "Show Menu Button",
                        subtitle = "Кнопка запуска Mini App слева от поля ввода",
                        checked = menuEnabled,
                        onCheckedChange = { enabled ->
                            menuEnabled = enabled
                            BotRegistry.updateCustomBot(bot.id) {
                                if (!enabled) {
                                    it.menuButtonUrl = null
                                } else {
                                    val fallback = menuUrl.ifBlank { bot.webApps.firstOrNull()?.url.orEmpty() }
                                    menuUrl = fallback
                                    it.menuButtonUrl = fallback.takeIf { u -> u.isNotBlank() }
                                    it.menuButtonText = menuText.ifBlank { "Open" }
                                }
                            }
                        }
                    )
                    if (menuEnabled) {
                        BfDivider()
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Live Telegram Composer Preview
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF0F151D),
                                border = BorderStroke(0.75.dp, BfPalette.Border)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = BfPalette.Blue
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            MiniAppSquareOutlineIcon(size = 16.dp)
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = menuText.ifBlank { "Open" },
                                                color = Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(20.dp),
                                        color = Color(0xFF1D2734)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Сообщение", color = BfPalette.TextSecondary, fontSize = 13.sp)
                                            Icon(Icons.Filled.AttachFile, contentDescription = null, tint = BfPalette.TextSecondary, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Surface(shape = CircleShape, color = BfPalette.Blue, modifier = Modifier.size(34.dp)) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Filled.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                                        }
                                    }
                                }
                            }

                            BfOutlinedField(
                                value = menuText,
                                onValueChange = { if (it.length <= 20) menuText = it },
                                label = "Button Text",
                                placeholder = "Open"
                            )
                            BfOutlinedField(
                                value = menuUrl,
                                onValueChange = { menuUrl = it },
                                label = "App URL (internal:// или https://)",
                                placeholder = "https://... или выберите внутренний Mini App"
                            )
                            if (bot.webApps.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(bot.webApps, key = { it.shortName }) { app ->
                                        FilterChip(
                                            selected = menuUrl == app.url,
                                            onClick = {
                                                menuUrl = app.url
                                                if (menuText == "Open" || menuText.isBlank()) {
                                                    menuText = app.title.take(16)
                                                }
                                            },
                                            label = { Text(app.title, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = {
                                    val cleanUrl = menuUrl.trim()
                                    val valid = InternalMiniAppTemplates.isInternalUrl(cleanUrl) ||
                                        BotFatherProtocol.validateHttpsUrl(cleanUrl) != null
                                    if (!valid) {
                                        Toast.makeText(context, "Укажите https:// или internal:// адрес", Toast.LENGTH_SHORT).show()
                                        return@Button
                                    }
                                    BotRegistry.updateCustomBot(bot.id) {
                                        it.menuButtonText = menuText.trim().ifBlank { "Open" }
                                        it.menuButtonUrl = cleanUrl
                                    }
                                    Toast.makeText(context, "Кнопка меню сохранена", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth().height(44.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                            ) {
                                Text("Save Menu Button", color = Color.White)
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("Main App")
                BfCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Launch Mode", color = BfPalette.TextSecondary, fontSize = 12.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "COMPACT" to "Compact",
                                "FULLSIZE" to "Fullsize",
                                "FULLSCREEN" to "Fullscreen"
                            ).forEach { (modeKey, modeLabel) ->
                                val selected = ext.mainAppMode == modeKey
                                Surface(
                                    onClick = {
                                        BotRegistry.updateCustomBot(bot.id) {
                                            it.writeExtendedConfig(ext.copy(mainAppMode = modeKey))
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) BfPalette.Blue.copy(alpha = 0.22f) else BfPalette.InputBg,
                                    border = BorderStroke(1.dp, if (selected) BfPalette.Blue else BfPalette.Border)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(width = 30.dp, height = 42.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0xFF0E141C))
                                                .border(1.dp, if (selected) BfPalette.BlueLight else Color.White.copy(alpha = 0.16f), RoundedCornerShape(6.dp)),
                                            contentAlignment = Alignment.BottomCenter
                                        ) {
                                            val hFrac = when (modeKey) {
                                                "COMPACT" -> 0.55f
                                                "FULLSIZE" -> 0.85f
                                                else -> 1f
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height((42 * hFrac).dp)
                                                    .background(if (selected) BfPalette.Blue.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.14f))
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = modeLabel,
                                            color = if (selected) BfPalette.BlueLight else BfPalette.TextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                    BfDivider()
                    BfNavigationRow(
                        icon = Icons.Filled.Palette,
                        iconTint = BfPalette.Purple,
                        title = "Launch Screen",
                        subtitle = "Цвета Light/Dark и иконка загрузки",
                        onClick = onOpenLaunchScreenEditor
                    )
                    BfDivider()
                    BfToggleRow(
                        title = "Same-Origin Restriction",
                        subtitle = "Ограничить переходы внешним origin внутри WebView",
                        checked = ext.sameOriginRestriction,
                        onCheckedChange = { checked ->
                            BotRegistry.updateCustomBot(bot.id) {
                                it.writeExtendedConfig(ext.copy(sameOriginRestriction = checked))
                            }
                        }
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BfSectionHeader("Внутренние Mini Apps (${bot.webApps.size})")
                    Text(
                        text = "+ Внешний URL",
                        color = BfPalette.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable { showExternalAppDialog = true }
                    )
                }

                Button(
                    onClick = onCreateInternalApp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("bf_create_internal_miniapp_btn"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Создать внутренний Mini App", color = Color.White, fontWeight = FontWeight.SemiBold)
                }

                if (bot.webApps.isNotEmpty()) {
                    BfCard {
                        bot.webApps.forEachIndexed { idx, app ->
                            if (idx > 0) BfDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onEditInternalApp(app.shortName) }
                                ) {
                                    Text(app.title, color = BfPalette.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                    Text(
                                        text = "t.me/${bot.id}/${app.shortName}" + if (app.isInternal) " • ${app.templateId}" else " • HTTPS",
                                        color = BfPalette.TextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onLaunchMiniApp(bot.id, app.url) }) {
                                    Icon(Icons.Filled.OpenInNew, contentDescription = "Открыть", tint = BfPalette.BlueLight)
                                }
                                IconButton(onClick = { onEditInternalApp(app.shortName) }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Редактировать", tint = BfPalette.TextSecondary)
                                }
                                IconButton(onClick = {
                                    BotRegistry.updateCustomBot(bot.id) { target ->
                                        target.webApps.removeAll { it.shortName == app.shortName }
                                        if (target.menuButtonUrl == app.url) {
                                            target.menuButtonUrl = null
                                        }
                                    }
                                }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = BfPalette.Red)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExternalAppDialog) {
        var title by remember { mutableStateOf("") }
        var shortName by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("https://") }
        AlertDialog(
            onDismissRequest = { showExternalAppDialog = false },
            containerColor = BfPalette.Card,
            title = { Text("Add External Web App", color = BfPalette.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BfOutlinedField(value = title, onValueChange = { title = it }, label = "Title")
                    BfOutlinedField(value = shortName, onValueChange = { shortName = it }, label = "Short Name (a-z, 0-9)")
                    BfOutlinedField(value = url, onValueChange = { url = it }, label = "HTTPS URL")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cleanUrl = BotFatherProtocol.validateHttpsUrl(url)
                    val cleanShort = shortName.trim().lowercase()
                    if (title.isBlank() || !BotFatherProtocol.validateShortName(cleanShort) || cleanUrl == null) {
                        Toast.makeText(context, "Проверьте название, short name и HTTPS URL", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    BotRegistry.updateCustomBot(bot.id) { target ->
                        target.webApps.removeAll { it.shortName.equals(cleanShort, ignoreCase = true) }
                        target.webApps.add(BotWebApp(shortName = cleanShort, title = title.trim(), url = cleanUrl, isInternal = false))
                    }
                    showExternalAppDialog = false
                }) {
                    Text("Save", color = BfPalette.BlueLight)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExternalAppDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun BfInternalAppBuilderScreen(
    bot: CustomBot,
    existingShortName: String?,
    onSaved: () -> Unit,
    onLaunchPreview: (botId: String, url: String) -> Unit
) {
    val context = LocalContext.current
    val existing = remember(bot.id, existingShortName) {
        bot.webApps.firstOrNull { it.shortName.equals(existingShortName, ignoreCase = true) }
    }
    var templateId by remember { mutableStateOf(existing?.templateId ?: "shop") }
    var title by remember { mutableStateOf(existing?.title ?: "Мой Mini App") }
    var shortName by remember { mutableStateOf(existing?.shortName ?: "shop") }
    var description by remember { mutableStateOf(existing?.description ?: "Персонализированный Mini App для @${bot.id}") }
    var accentHex by remember { mutableStateOf(existing?.accentColorHex ?: "#2AABEE") }
    var ctaText by remember { mutableStateOf(existing?.ctaText ?: "Отправить") }
    var itemsConfig by remember {
        mutableStateOf(
            existing?.itemsConfig?.takeIf { it.isNotBlank() }
                ?: "Starter Pack — 290 ★\nPro Access — 750 ★\nVIP Pass — 1500 ★"
        )
    }
    var customHtml by remember { mutableStateOf(existing?.internalHtml.orEmpty()) }
    var launchMode by remember { mutableStateOf(existing?.launchMode ?: "FULLSIZE") }
    var bindAsMenuButton by remember { mutableStateOf(bot.menuButtonUrl == existing?.url || existing == null) }

    val accents = listOf("#2AABEE", "#24B47E", "#7C5CFF", "#F59E0B", "#EC4899", "#EF5350")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { BfSectionHeader("Конструктор внутреннего Mini App") }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(InternalMiniAppTemplates.presets, key = { it.id }) { preset ->
                        FilterChip(
                            selected = templateId == preset.id,
                            onClick = {
                                templateId = preset.id
                                if (existing == null) {
                                    shortName = preset.defaultShortName
                                    ctaText = preset.defaultCta
                                    accentHex = preset.defaultAccentHex
                                }
                            },
                            label = { Text(preset.title) }
                        )
                    }
                }
            }

            item { BfOutlinedField(value = title, onValueChange = { title = it }, label = "Название Mini App", modifier = Modifier.testTag("internal_app_title_input")) }
            item {
                BfOutlinedField(
                    value = shortName,
                    onValueChange = { shortName = it.lowercase().replace(" ", "_") },
                    label = "Short Name",
                    prefix = { Text("t.me/${bot.id}/", color = BfPalette.TextSecondary) }
                )
            }
            item { BfOutlinedField(value = description, onValueChange = { description = it }, label = "Подзаголовок", singleLine = false, minLines = 2) }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Акцентный цвет", color = BfPalette.TextSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        accents.forEach { hex ->
                            val c = Color(android.graphics.Color.parseColor(hex))
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(
                                        width = if (accentHex == hex) 3.dp else 1.dp,
                                        color = if (accentHex == hex) Color.White else Color.White.copy(alpha = 0.25f),
                                        shape = CircleShape
                                    )
                                    .clickable { accentHex = hex }
                            )
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("COMPACT" to "Compact", "FULLSIZE" to "Fullsize", "FULLSCREEN" to "Fullscreen").forEach { (key, label) ->
                        FilterChip(
                            selected = launchMode == key,
                            onClick = { launchMode = key },
                            label = { Text(label) }
                        )
                    }
                }
            }

            if (templateId == "custom_html") {
                item {
                    BfOutlinedField(
                        value = customHtml,
                        onValueChange = { customHtml = it },
                        label = "HTML / CSS / JS код",
                        placeholder = "<div>...</div>",
                        singleLine = false,
                        minLines = 6
                    )
                }
            } else {
                item { BfOutlinedField(value = ctaText, onValueChange = { ctaText = it }, label = "Текст главной кнопки") }
                if (templateId != "form") {
                    item {
                        BfOutlinedField(
                            value = itemsConfig,
                            onValueChange = { itemsConfig = it },
                            label = "Элементы / Вопросы / Метрики (по строке)",
                            singleLine = false,
                            minLines = 4
                        )
                    }
                }
            }

            item {
                BfCard {
                    BfToggleRow(
                        title = "Назначить на кнопку меню слева",
                        subtitle = "Появляется как кнопка запуска в чате бота",
                        checked = bindAsMenuButton,
                        onCheckedChange = { bindAsMenuButton = it }
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        fun persistApp(): BotWebApp? {
            val cleanShort = shortName.trim().lowercase()
            if (title.isBlank() || !BotFatherProtocol.validateShortName(cleanShort)) {
                Toast.makeText(context, "Укажите название и short name (от 3 символов a-z0-9_)", Toast.LENGTH_SHORT).show()
                return null
            }
            val internalUrl = InternalMiniAppTemplates.internalUrl(bot.id, cleanShort)
            val generatedHtml = InternalMiniAppTemplates.buildTemplateHtml(
                templateId = templateId,
                title = title.trim(),
                subtitle = description.trim(),
                accentHex = accentHex,
                ctaText = ctaText.trim(),
                itemsRaw = itemsConfig,
                botUsername = bot.id,
                customHtmlOverride = customHtml
            )
            val ext = bot.readExtendedConfig()
            val newApp = BotWebApp(
                shortName = cleanShort,
                title = title.trim(),
                description = description.trim(),
                url = internalUrl,
                isInternal = true,
                templateId = templateId,
                internalHtml = generatedHtml,
                launchMode = launchMode,
                accentColorHex = accentHex,
                lightBgColorHex = ext.launchScreen.lightBgColorHex,
                lightHeaderColorHex = ext.launchScreen.lightHeaderColorHex,
                darkBgColorHex = ext.launchScreen.darkBgColorHex,
                darkHeaderColorHex = ext.launchScreen.darkHeaderColorHex,
                splashIconId = ext.launchScreen.splashIconId,
                itemsConfig = itemsConfig,
                ctaText = ctaText.trim().ifBlank { "Отправить" }
            )
            BotRegistry.updateCustomBot(bot.id) { target ->
                target.webApps.removeAll {
                    it.shortName.equals(cleanShort, ignoreCase = true) ||
                        (existingShortName != null && it.shortName.equals(existingShortName, ignoreCase = true))
                }
                target.webApps.add(newApp)
                if (bindAsMenuButton) {
                    target.menuButtonText = newApp.title.take(16)
                    target.menuButtonUrl = newApp.url
                }
                target.miniAppUrl = newApp.url
                target.miniAppTitle = newApp.title
                target.miniAppShortName = newApp.shortName
            }
            return newApp
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { persistApp()?.let { onSaved() } },
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Сохранить", color = BfPalette.TextPrimary)
            }
            Button(
                onClick = {
                    persistApp()?.let { app ->
                        onLaunchPreview(bot.id, app.url)
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("bf_save_and_launch_internal_app"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
            ) {
                Text("Запустить", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun BfLaunchScreenEditorScreen(
    bot: CustomBot,
    onSaved: () -> Unit
) {
    val ext = remember(bot.id, bot.extendedConfigJson) { bot.readExtendedConfig() }
    var lightBg by remember { mutableStateOf(ext.launchScreen.lightBgColorHex) }
    var darkBg by remember { mutableStateOf(ext.launchScreen.darkBgColorHex) }
    var splashIcon by remember { mutableStateOf(ext.launchScreen.splashIconId) }

    val lightSwatches = listOf("#FFFFFF", "#F4F6F9", "#EAF4FF", "#FFF7ED")
    val darkSwatches = listOf("#17212B", "#141A23", "#1E1B2E", "#0F172A")
    val icons = listOf(
        "sparkles" to Icons.Filled.AutoAwesome,
        "rocket" to Icons.Filled.RocketLaunch,
        "bolt" to Icons.Filled.Bolt,
        "shop" to Icons.Filled.ShoppingBag,
        "game" to Icons.Filled.SportsEsports,
        "code" to Icons.Filled.Code
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BfSectionHeader("Launch Screen Customization")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            listOf("Light" to lightBg, "Dark" to darkBg).forEach { (label, hex) ->
                val bg = Color(android.graphics.Color.parseColor(hex))
                val fg = if (label == "Light") Color(0xFF111827) else Color.White
                Surface(
                    modifier = Modifier.weight(1f).height(130.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = bg,
                    border = BorderStroke(1.dp, BfPalette.Border)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        val iconVec = icons.firstOrNull { it.first == splashIcon }?.second ?: Icons.Filled.AutoAwesome
                        Icon(iconVec, contentDescription = null, tint = BfPalette.Blue, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(label, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
        }

        BfCard {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Light Background", color = BfPalette.TextSecondary, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    lightSwatches.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(android.graphics.Color.parseColor(hex)))
                                .border(if (lightBg == hex) 3.dp else 1.dp, if (lightBg == hex) BfPalette.Blue else Color.Gray, CircleShape)
                                .clickable { lightBg = hex }
                        )
                    }
                }
                Text("Dark Background", color = BfPalette.TextSecondary, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    darkSwatches.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(android.graphics.Color.parseColor(hex)))
                                .border(if (darkBg == hex) 3.dp else 1.dp, if (darkBg == hex) BfPalette.Blue else Color.White.copy(alpha = 0.2f), CircleShape)
                                .clickable { darkBg = hex }
                        )
                    }
                }
                Text("Splash Icon", color = BfPalette.TextSecondary, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(icons) { (id, vec) ->
                        Surface(
                            onClick = { splashIcon = id },
                            shape = RoundedCornerShape(12.dp),
                            color = if (splashIcon == id) BfPalette.Blue.copy(alpha = 0.22f) else BfPalette.InputBg,
                            border = BorderStroke(1.dp, if (splashIcon == id) BfPalette.Blue else BfPalette.Border),
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(vec, contentDescription = id, tint = if (splashIcon == id) BfPalette.BlueLight else BfPalette.TextPrimary)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))
        Button(
            onClick = {
                BotRegistry.updateCustomBot(bot.id) { target ->
                    val cfg = target.readExtendedConfig()
                    val nextSplash = cfg.launchScreen.copy(
                        lightBgColorHex = lightBg,
                        lightHeaderColorHex = lightBg,
                        darkBgColorHex = darkBg,
                        darkHeaderColorHex = darkBg,
                        splashIconId = splashIcon
                    )
                    target.writeExtendedConfig(cfg.copy(launchScreen = nextSplash))
                }
                onSaved()
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
        ) {
            Text("Save Launch Screen", color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}
