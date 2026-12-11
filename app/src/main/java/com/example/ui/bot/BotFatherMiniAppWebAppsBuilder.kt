package com.example.ui.bot

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.DirectLinkItem
import com.example.data.MiniAppConfig
import com.example.data.MiniAppLaunchScreenConfig
import com.example.data.MiniAppMainAppConfig
import com.example.data.MiniAppMenuButtonConfig
import com.example.data.isMiniAppLaunchUrl
import com.example.data.miniAppDirectLinkPrefix
import com.example.miniapp.MiniAppLaunchMode
import com.example.miniapp.MiniAppThemeParams
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.BotWebApp
import com.example.ui.botapi.CustomBot
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BfMiniAppsScreen(
    bot: CustomBot,
    onCreateInternalApp: () -> Unit,
    onEditInternalApp: (String) -> Unit,
    onOpenMenuButton: () -> Unit,
    onOpenMainApp: () -> Unit,
    onOpenDirectLink: (String?) -> Unit,
    onLaunchMiniApp: (botId: String, url: String) -> Unit
) {
    val botsVersion by BotRegistry.botsVersion.collectAsStateWithLifecycle()
    val config = remember(bot, botsVersion) { bot.readMiniAppConfig() }
    val internalApps = remember(bot, botsVersion) { bot.webApps.filter { it.isInternal } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Filled.Apps, null, Modifier.size(56.dp), tint = BfPalette.BlueLight)
                Text("Mini Apps", color = BfPalette.TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
        }
        item {
            BfCard {
                BfNavigationRow(
                    title = "Menu Button",
                    trailingText = if (config.menuButton.enabled) "Enabled" else "Disabled",
                    onClick = onOpenMenuButton
                )
                BfDivider()
                BfNavigationRow(
                    title = "Main App",
                    trailingText = if (config.mainApp.enabled) "Enabled" else "Disabled",
                    onClick = onOpenMainApp
                )
            }
        }
        item {
            BfCard {
                BfToggleRow(
                    title = "Same-Origin Restriction",
                    subtitle = "Only the Mini App’s origin can access its SDK and user data.",
                    checked = config.sameOriginRestriction,
                    onCheckedChange = { checked ->
                        updateMiniAppConfig(bot.id) { it.copy(sameOriginRestriction = checked) }
                    }
                )
            }
        }
        item {
            MiniAppHeading("Direct Links")
            BfCard {
                BfNavigationRow(
                    icon = Icons.Filled.AddCircleOutline,
                    title = "Create Direct Link",
                    titleColor = BfPalette.BlueLight,
                    onClick = { onOpenDirectLink(null) }
                )
            }
        }
        items(config.directLinks, key = { it.id }) { link ->
            BfMediaLinkRow(
                title = link.title,
                shareUrl = link.shareUrl(bot.id),
                cover = link.coverMediaUri,
                optionsLabel = "Direct Link options",
                onEdit = { onOpenDirectLink(link.id) },
                onDelete = {
                    updateMiniAppConfig(bot.id) { current ->
                        current.copy(directLinks = current.directLinks.filterNot { it.id == link.id })
                    }
                }
            )
        }
        item {
            MiniAppHeading("Внутренние Mini Apps")
            Button(
                onClick = onCreateInternalApp,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("bf_create_internal_miniapp_btn"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
            ) {
                Text("Создать внутренний Mini App", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
        items(internalApps, key = { "internal:${it.shortName}" }) { app ->
            BfCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).clickable { onEditInternalApp(app.shortName) }.padding(vertical = 10.dp)) {
                        Text(
                            app.title,
                            color = BfPalette.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "t.me/${bot.id}/${app.shortName} • ${app.templateId}",
                            color = BfPalette.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onLaunchMiniApp(bot.id, app.url) }) {
                        Icon(Icons.Filled.OpenInNew, "Открыть", tint = BfPalette.BlueLight)
                    }
                    IconButton(onClick = { onEditInternalApp(app.shortName) }) {
                        Icon(Icons.Filled.Edit, "Редактировать", tint = BfPalette.TextSecondary)
                    }
                    IconButton(onClick = {
                        BotRegistry.updateCustomBot(bot.id) { target ->
                            val current = target.readMiniAppConfig()
                            target.webApps.removeAll { it.shortName == app.shortName }
                            target.writeMiniAppConfig(
                                current.copy(
                                    menuButton = if (current.menuButton.url == app.url) {
                                        MiniAppMenuButtonConfig()
                                    } else current.menuButton,
                                    mainApp = if (current.mainApp.url == app.url) {
                                        current.mainApp.copy(enabled = false, url = "")
                                    } else current.mainApp,
                                    directLinks = current.directLinks.filterNot { it.targetUrl == app.url }
                                )
                            )
                        }
                    }) {
                        Icon(Icons.Filled.Delete, "Удалить", tint = BfPalette.Red)
                    }
                }
            }
        }
    }
}

@Composable
internal fun BfMediaLinkRow(
    title: String,
    shareUrl: String,
    cover: String?,
    optionsLabel: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    thumbnailModifier: Modifier = Modifier.size(44.dp),
    placeholderIcon: @Composable () -> Unit = { MiniAppSquareOutlineIcon(tint = BfPalette.BlueLight, size = 20.dp) }
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    BfCard {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = thumbnailModifier.clip(RoundedCornerShape(8.dp)).background(BfPalette.HeaderPill),
                contentAlignment = Alignment.Center
            ) {
                if (cover.isNullOrBlank()) {
                    placeholderIcon()
                } else {
                    AsyncImage(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(
                    title,
                    color = BfPalette.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    shareUrl.removePrefix("https://"),
                    color = BfPalette.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreHoriz, optionsLabel, tint = BfPalette.TextSecondary)
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = BfPalette.HeaderPill
                ) {
                    DropdownMenuItem(
                        text = { Text("Copy Link", color = BfPalette.TextPrimary) },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, null, tint = BfPalette.TextPrimary) },
                        onClick = {
                            menuOpen = false
                            context.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText(title, shareUrl))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Edit", color = BfPalette.TextPrimary) },
                        leadingIcon = { Icon(Icons.Filled.Edit, null, tint = BfPalette.TextPrimary) },
                        onClick = {
                            menuOpen = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = BfPalette.Red) },
                        leadingIcon = { Icon(Icons.Filled.Delete, null, tint = BfPalette.Red) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun BfMenuButtonEditorScreen(bot: CustomBot, onSaved: () -> Unit) {
    val context = LocalContext.current
    val settings = bot.readMiniAppConfig().menuButton
    var url by rememberSaveable(bot.id) { mutableStateOf(settings.url) }
    var title by rememberSaveable(bot.id) { mutableStateOf(settings.title) }
    val apps = bot.webApps.filter { it.isInternal }

    MiniAppEditor("Menu Button", onSave = {
        val savedUrl = settingsUrl(bot, url)
        if (savedUrl == null) {
            Toast.makeText(context, "Введите корректный HTTP/HTTPS URL или выберите внутренний Mini App.", Toast.LENGTH_SHORT).show()
        } else {
            updateMiniAppConfig(bot.id) {
                it.copy(
                    menuButton = MiniAppMenuButtonConfig(
                        enabled = savedUrl.isNotEmpty(),
                        title = title.trim().ifBlank { "Open" },
                        url = savedUrl
                    )
                )
            }
            onSaved()
        }
    }) {
        BfCard {
            Box(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(BfPalette.HeaderPill).padding(10.dp)) {
                Row(
                    modifier = Modifier.clip(CircleShape).background(BfPalette.Blue).padding(horizontal = 14.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniAppSquareOutlineIcon()
                    Text(
                        title.ifBlank { "Open" },
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            BfDivider()
            MiniAppField(url, { url = it }, "Enter URL", keyboardType = KeyboardType.Uri)
            BfDivider()
            MiniAppField(title, { title = it }, "Enter Title")
        }
        if (apps.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(apps, key = { it.shortName }) { app ->
                    FilterChip(selected = url == app.url, onClick = { url = app.url }, label = { Text(app.title) })
                }
            }
        }
        if (settings.enabled) MiniAppHint("Clear the URL and save to disable the Menu Button.")
    }
}

@Composable
fun BfMainAppEditorScreen(bot: CustomBot, onOpenLaunchScreen: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val settings = bot.readMiniAppConfig().mainApp
    var url by rememberSaveable(bot.id) { mutableStateOf(settings.url) }
    var launchMode by rememberSaveable(bot.id) { mutableStateOf(settings.launchMode) }

    MiniAppEditor("Main App", onSave = {
        val savedUrl = settingsUrl(bot, url)
        if (savedUrl == null) {
            Toast.makeText(context, "Введите корректный HTTP/HTTPS URL или выберите внутренний Mini App.", Toast.LENGTH_SHORT).show()
        } else {
            updateMiniAppConfig(bot.id) {
                it.copy(mainApp = MiniAppMainAppConfig(enabled = savedUrl.isNotEmpty(), url = savedUrl, launchMode = launchMode))
            }
            onSaved()
        }
    }) {
        BfCard { MiniAppField(url, { url = it }, "Enter URL", keyboardType = KeyboardType.Uri) }
        if (settings.enabled) MiniAppHint("Clear the URL and save to disable the Main App.")
        val apps = bot.webApps.filter { it.isInternal }
        if (apps.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(apps, key = { it.shortName }) { app ->
                    FilterChip(selected = url == app.url, onClick = { url = app.url }, label = { Text(app.title) })
                }
            }
        }
        MiniAppHeading("Launch Mode")
        BfCard {
            Row(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MiniAppLaunchMode.entries.forEach { mode ->
                    LaunchModeTile(mode, launchMode == mode, Modifier.weight(1f)) { launchMode = mode }
                }
            }
        }
        BfCard { BfNavigationRow(title = "Launch Screen", onClick = onOpenLaunchScreen) }
    }
}

@Composable
private fun LaunchModeTile(mode: MiniAppLaunchMode, selected: Boolean, modifier: Modifier, onSelect: () -> Unit) {
    val label = when (mode) {
        MiniAppLaunchMode.COMPACT -> "Compact"
        MiniAppLaunchMode.FULLSIZE -> "Fullsize"
        MiniAppLaunchMode.FULLSCREEN -> "Fullscreen"
    }
    val frame = RoundedCornerShape(10.dp)
    val fill = if (selected) BfPalette.Blue else BfPalette.BlueLight.copy(alpha = 0.24f)
    Column(
        modifier = modifier.clip(RoundedCornerShape(10.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier.size(width = 48.dp, height = 82.dp).clip(frame)
                .border(1.5.dp, fill, frame),
            contentAlignment = Alignment.BottomCenter
        ) {
            when (mode) {
                MiniAppLaunchMode.COMPACT -> Box(
                    Modifier.padding(3.dp).fillMaxWidth().height(49.dp).clip(RoundedCornerShape(6.dp)).background(fill)
                )
                MiniAppLaunchMode.FULLSIZE -> Column(Modifier.fillMaxSize().padding(3.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        null,
                        Modifier.padding(start = 2.dp).size(10.dp),
                        tint = BfPalette.TextSecondary
                    )
                    Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(fill))
                }
                MiniAppLaunchMode.FULLSCREEN -> Box(Modifier.fillMaxSize().background(fill)) {
                    Box(Modifier.padding(6.dp).size(width = 10.dp, height = 4.dp).clip(CircleShape).background(Color.White))
                }
            }
        }
        Text(
            label,
            modifier = Modifier.clip(CircleShape).background(if (selected) BfPalette.Blue else Color.Transparent)
                .padding(horizontal = 7.dp, vertical = 4.dp),
            color = if (selected) Color.White else BfPalette.TextSecondary,
            fontSize = 12.sp,
            maxLines = 1
        )
    }
}

@Composable
fun BfLaunchScreenEditorScreen(bot: CustomBot, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = bot.readMiniAppConfig().launchScreen
    var darkMode by rememberSaveable(bot.id) { mutableStateOf(false) }
    var lightBg by rememberSaveable(bot.id) { mutableStateOf(settings.lightBgColor) }
    var lightHeader by rememberSaveable(bot.id) { mutableStateOf(settings.lightHeaderColor) }
    var darkBg by rememberSaveable(bot.id) { mutableStateOf(settings.darkBgColor) }
    var darkHeader by rememberSaveable(bot.id) { mutableStateOf(settings.darkHeaderColor) }
    var splashIcon by rememberSaveable(bot.id) { mutableStateOf(settings.splashIconUri) }
    var colorField by rememberSaveable(bot.id) { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { splashIcon = it.toString() }
    }

    val background = if (darkMode) darkBg else lightBg
    val header = if (darkMode) darkHeader else lightHeader
    val defaultTheme = remember(darkMode) { MiniAppThemeParams.create(isDark = darkMode) }
    val defaultBackground = parsePreviewColor(defaultTheme.bgColor, Color.White)
    val defaultHeader = parsePreviewColor(defaultTheme.headerBgColor, defaultBackground)
    MiniAppEditor("Launch Screen", saving = saving, onSave = {
        val previewUri = splashIcon
        val draft = MiniAppLaunchScreenConfig(lightBg, lightHeader, darkBg, darkHeader, previewUri)
        saving = true
        scope.launch {
            try {
                val uri = storePickedMedia(context, previewUri, settings.splashIconUri)
                updateMiniAppConfig(bot.id) { it.copy(launchScreen = draft.copy(splashIconUri = uri)) }
                onSaved()
            } catch (_: IOException) {
                Toast.makeText(context, "Could not save the splash icon.", Toast.LENGTH_SHORT).show()
            } finally {
                saving = false
            }
        }
    }) {
        BfCard {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !darkMode, onClick = { darkMode = false }, label = { Text("Light Mode") })
                    FilterChip(selected = darkMode, onClick = { darkMode = true }, label = { Text("Dark Mode") })
                }
                Column(
                    modifier = Modifier.widthIn(max = 156.dp).fillMaxWidth().aspectRatio(0.62f)
                        .clip(RoundedCornerShape(12.dp)).background(parsePreviewColor(background, defaultBackground))
                ) {
                    Box(
                        Modifier.fillMaxWidth().height(28.dp).background(parsePreviewColor(header, defaultHeader))
                    )
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        if (splashIcon == null) {
                            Icon(
                                Icons.Filled.SmartToy,
                                null,
                                Modifier.size(58.dp),
                                tint = (if (darkMode) Color.White else Color.Black).copy(alpha = 0.28f)
                            )
                        } else {
                            AsyncImage(splashIcon, "Splash icon", Modifier.size(72.dp), contentScale = ContentScale.Fit)
                        }
                    }
                }
                MiniAppMediaButton("Set Splash Icon") { picker.launch(arrayOf("image/*")) }
                if (splashIcon != null) {
                    TextButton(onClick = { splashIcon = null }) {
                        Text("Remove Splash Icon", color = BfPalette.TextSecondary)
                    }
                }
            }
            BfDivider()
            BfNavigationRow(title = "Background color", trailingText = background ?: "Default", onClick = {
                colorField = "Background color"
            })
            BfDivider()
            BfNavigationRow(title = "Header color", trailingText = header ?: "Default", onClick = {
                colorField = "Header color"
            })
            BfDivider()
            BfNavigationRow(title = "Reset colors to default", titleColor = BfPalette.Red, onClick = {
                if (darkMode) {
                    darkBg = null
                    darkHeader = null
                } else {
                    lightBg = null
                    lightHeader = null
                }
            })
        }
    }

    colorField?.let { field ->
        val isBackground = field == "Background color"
        ColorPickerDialog(
            initial = if (isBackground) parsePreviewColor(background, defaultBackground) else parsePreviewColor(header, defaultHeader),
            onDismiss = { colorField = null },
            onSelect = { selected ->
                when {
                    darkMode && isBackground -> darkBg = selected
                    darkMode -> darkHeader = selected
                    isBackground -> lightBg = selected
                    else -> lightHeader = selected
                }
                colorField = null
            }
        )
    }
}

@Composable
private fun ColorPickerDialog(initial: Color, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val initialHsv = remember(initial) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) }
    }
    var custom by rememberSaveable { mutableStateOf(false) }
    var hue by rememberSaveable { mutableStateOf(initialHsv[0]) }
    var saturation by rememberSaveable { mutableStateOf(initialHsv[1]) }
    var value by rememberSaveable { mutableStateOf(initialHsv[2]) }
    val selected = Color.hsv(hue, saturation, value)
    val hex = String.format(Locale.ROOT, "#%06X", selected.toArgb() and 0xFFFFFF)
    val rainbow = listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BfPalette.Card,
        title = { Text("Выберите цвет", color = BfPalette.TextPrimary) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (custom) {
                    HsvSlider("Тон", hue, 0f..360f, rainbow) { hue = it }
                    HsvSlider(
                        "Насыщенность", saturation, 0f..1f,
                        listOf(Color.hsv(hue, 0f, value), Color.hsv(hue, 1f, value))
                    ) { saturation = it }
                    HsvSlider(
                        "Значение", value, 0f..1f, listOf(Color.Black, Color.hsv(hue, saturation, 1f))
                    ) { value = it }
                } else {
                    val suggestions = listOf(Color.Red, Color.Cyan, Color.Blue, Color.Green, Color.Magenta, Color.Yellow, Color.Black, Color.White)
                    suggestions.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { color ->
                                val shape = RoundedCornerShape(7.dp)
                                val colorHex = String.format(Locale.ROOT, "#%06X", color.toArgb() and 0xFFFFFF)
                                Box(
                                    Modifier.weight(1f).aspectRatio(1f).clip(shape)
                                        .border(if (color == selected) 2.dp else 1.dp, BfPalette.TextSecondary, shape)
                                        .semantics { contentDescription = colorHex }
                                        .selectable(selected = color == selected, role = Role.RadioButton) {
                                            val hsv = FloatArray(3)
                                            android.graphics.Color.colorToHSV(color.toArgb(), hsv)
                                            hue = hsv[0]
                                            saturation = hsv[1]
                                            value = hsv[2]
                                        }
                                        .padding(5.dp).background(color, RoundedCornerShape(3.dp))
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Выбранный цвет", color = BfPalette.TextPrimary, fontWeight = FontWeight.Medium)
                        Text(hex, color = BfPalette.TextSecondary, fontSize = 13.sp)
                    }
                    val shape = RoundedCornerShape(6.dp)
                    Box(Modifier.size(42.dp).clip(shape).background(selected).border(1.dp, BfPalette.TextSecondary, shape))
                }
                TextButton(onClick = { custom = !custom }) {
                    Text(if (custom) "Предложения" else "Свой вариант", color = BfPalette.BlueLight)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена", color = BfPalette.TextSecondary) }
        },
        confirmButton = {
            TextButton(onClick = { onSelect(hex) }) { Text("Установить", color = BfPalette.BlueLight) }
        }
    )
}

@Composable
private fun HsvSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    gradient: List<Color>,
    onValueChange: (Float) -> Unit
) {
    Text(label, color = BfPalette.TextPrimary)
    Box(Modifier.fillMaxWidth().height(45.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 5.dp).height(23.dp)
                .background(Brush.horizontalGradient(gradient), RoundedCornerShape(5.dp))
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = BfPalette.BlueLight,
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent
            ),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label }
        )
    }
}

@Composable
fun BfDirectLinkEditorScreen(bot: CustomBot, linkId: String?, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val existing = bot.readMiniAppConfig().directLinks.firstOrNull { it.id == linkId }
    var url by rememberSaveable(bot.id, linkId) { mutableStateOf(existing?.targetUrl.orEmpty()) }
    var title by rememberSaveable(bot.id, linkId) { mutableStateOf(existing?.title.orEmpty()) }
    var description by rememberSaveable(bot.id, linkId) { mutableStateOf(existing?.description.orEmpty()) }
    var slug by rememberSaveable(bot.id, linkId) { mutableStateOf(existing?.slug.orEmpty()) }
    var cover by rememberSaveable(bot.id, linkId) { mutableStateOf(existing?.coverMediaUri) }
    var saving by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { cover = it.toString() }
    }
    val prefix = miniAppDirectLinkPrefix(bot.id).removePrefix("https://")

    MiniAppEditor("Direct Link", if (linkId == null) "Create" else "Save", saving = saving, onSave = save@{
        val savedUrl = settingsUrl(bot, url).orEmpty()
        val savedSlug = slug.trim().lowercase(Locale.ROOT)
        if (savedUrl.isEmpty() || title.isBlank() || !BotFatherProtocol.validateShortName(savedSlug)) {
            Toast.makeText(context, "Enter a valid URL and title. Use 3–30 letters, digits or underscores for the link.", Toast.LENGTH_LONG).show()
            return@save
        }
        val draft = DirectLinkItem(
            id = linkId ?: UUID.randomUUID().toString(),
            slug = savedSlug,
            targetUrl = savedUrl,
            title = title.trim(),
            description = description.trim(),
            coverMediaUri = cover
        )
        saving = true
        scope.launch {
            try {
                val uri = storePickedMedia(context, draft.coverMediaUri, existing?.coverMediaUri)
                val item = draft.copy(coverMediaUri = uri)
                var error: String? = "The bot is unavailable."
                BotRegistry.updateCustomBot(bot.id) { target ->
                    val config = target.readMiniAppConfig()
                    val index = config.directLinks.indexOfFirst { it.id == item.id }
                    val duplicate = config.directLinks.any { it.id != item.id && it.slug.equals(item.slug, ignoreCase = true) } ||
                        target.webApps.any { it.isInternal && it.shortName.equals(item.slug, ignoreCase = true) }
                    when {
                        duplicate -> error = "This link is already in use."
                        linkId != null && index == -1 -> error = "This link has been deleted."
                        else -> {
                            val links = config.directLinks.toMutableList()
                            if (index == -1) links.add(item) else links[index] = item
                            target.writeMiniAppConfig(config.copy(directLinks = links))
                            error = null
                        }
                    }
                }
                if (error == null) {
                    onSaved()
                } else {
                    if (uri != null && uri != draft.coverMediaUri) Uri.parse(uri).path?.let { File(it).delete() }
                    Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                }
            } catch (_: IOException) {
                Toast.makeText(context, "Could not save the cover.", Toast.LENGTH_SHORT).show()
            } finally {
                saving = false
            }
        }
    }) {
        BfCard { MiniAppField(url, { url = it }, "Enter URL", keyboardType = KeyboardType.Uri) }
        MiniAppHeading("Metadata")
        BfCard {
            MiniAppMetadataPreview(title, description, cover, onRemove = { cover = null }) {
                picker.launch(arrayOf("image/*"))
            }
            BfDivider()
            MiniAppField(title, { title = it }, "Title")
            BfDivider()
            MiniAppField(description, { description = it }, "Description", singleLine = false)
        }
        BfCard {
            BoxWithConstraints {
                val prefixWidth = maxWidth * 0.7f
                MiniAppField(
                    value = slug,
                    onChange = { slug = it },
                    placeholder = "directlink",
                    prefix = {
                        Text(prefix, Modifier.widthIn(max = prefixWidth), color = BfPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                )
            }
        }
    }
}

@Composable
internal fun MiniAppMetadataPreview(title: String, description: String, cover: String?, onRemove: () -> Unit, onPick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = BfPalette.HeaderPill
        ) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(BfPalette.BlueLight))
                Column(
                    modifier = Modifier.weight(1f).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    MiniAppCover(cover, onPick)
                    Text(title.ifBlank { "Title" }, color = BfPalette.TextPrimary, fontWeight = FontWeight.Bold)
                    Text(description.ifBlank { "Description" }, color = BfPalette.TextPrimary)
                }
            }
        }
        MiniAppMediaButton("Set Photo or GIF", onPick)
        if (!cover.isNullOrBlank()) {
            TextButton(onClick = onRemove) { Text("Remove Cover", color = BfPalette.TextSecondary) }
        }
    }
}

@Composable
private fun MiniAppCover(cover: String?, onPick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp)).clickable(
            onClickLabel = "Set Photo or GIF", onClick = onPick
        ),
        contentAlignment = Alignment.Center
    ) {
        if (cover.isNullOrBlank()) {
            val outline = BfPalette.BlueLight
            Canvas(Modifier.fillMaxSize()) {
                val inset = 1.dp.toPx()
                drawRoundRect(
                    color = outline,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - 2 * inset, size.height - 2 * inset),
                    cornerRadius = CornerRadius(6.dp.toPx()),
                    style = Stroke(width = inset, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())))
                )
            }
            Icon(Icons.Filled.AddAPhoto, null, Modifier.size(30.dp), tint = outline)
        } else {
            AsyncImage(cover, "Cover", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
internal fun MiniAppEditor(
    title: String,
    action: String = "Save",
    saving: Boolean = false,
    onSave: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MiniAppHeading(title)
            content()
        }
        Surface(color = BfPalette.Card) {
            Button(
                onClick = onSave,
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp).height(49.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue, contentColor = Color.White)
            ) {
                Text(if (saving) "Saving…" else action, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun MiniAppHeading(title: String) {
    Text(
        title, Modifier.padding(start = 12.dp, bottom = 6.dp),
        color = BfPalette.TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold
    )
}

@Composable
private fun MiniAppHint(text: String) {
    Text(text, Modifier.padding(horizontal = 12.dp), color = BfPalette.TextSecondary, fontSize = 13.sp)
}

@Composable
internal fun MiniAppField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    prefix: @Composable (() -> Unit)? = null,
    readOnly: Boolean = false
) {
    TextField(
        value = value,
        onValueChange = onChange,
        readOnly = readOnly,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics { contentDescription = placeholder },
        placeholder = { Text(placeholder, color = BfPalette.TextSecondary) },
        prefix = prefix,
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 4,
        textStyle = TextStyle(fontSize = 15.sp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = TextFieldDefaults.colors(
            focusedTextColor = BfPalette.TextPrimary,
            unfocusedTextColor = BfPalette.TextPrimary,
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = BfPalette.BlueLight
        )
    )
}

@Composable
private fun MiniAppMediaButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = BfPalette.HeaderPill, contentColor = BfPalette.TextPrimary)
    ) {
        Icon(Icons.Filled.AddAPhoto, null, Modifier.size(17.dp))
        Spacer(Modifier.width(7.dp))
        Text(label)
    }
}

private fun settingsUrl(bot: CustomBot, input: String): String? {
    val url = input.trim()
    return when {
        url.isEmpty() -> url
        InternalMiniAppTemplates.isInternalUrl(url) ->
            bot.webApps.firstOrNull { it.isInternal && it.url.equals(url, ignoreCase = true) }?.url
        else -> BotFatherProtocol.validateWebAppUrl(url)?.takeIf(::isMiniAppLaunchUrl)
    }
}

private fun updateMiniAppConfig(botId: String, transform: (MiniAppConfig) -> MiniAppConfig) {
    BotRegistry.updateCustomBot(botId) { bot -> bot.writeMiniAppConfig(transform(bot.readMiniAppConfig())) }
}

private fun parsePreviewColor(hex: String?, fallback: Color): Color =
    hex?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() } ?: fallback

internal suspend fun storePickedMedia(context: Context, source: String?, previous: String?): String? {
    if (source == null || source == previous) return source
    val uri = Uri.parse(source)
    if (uri.scheme != "content") return source
    return withContext(Dispatchers.IO) {
        val folder = File(context.filesDir, "mini_app_media")
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Could not create media directory")
        val copy = File.createTempFile("mini_app_", null, folder)
        try {
            val image = context.contentResolver.openInputStream(uri) ?: throw IOException("Image could not be opened")
            image.use { input -> copy.outputStream().use { output -> input.copyTo(output) } }
            Uri.fromFile(copy).toString()
        } catch (e: SecurityException) {
            copy.delete()
            throw IOException("Could not access the selected image", e)
        } catch (e: IOException) {
            copy.delete()
            throw e
        }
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
            if (bot.readMiniAppConfig().directLinks.any { it.slug.equals(cleanShort, ignoreCase = true) }) {
                Toast.makeText(context, "Этот short name используется в Direct Links", Toast.LENGTH_SHORT).show()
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
                val config = target.readMiniAppConfig()
                target.webApps.removeAll {
                    it.shortName.equals(cleanShort, ignoreCase = true) ||
                        (existingShortName != null && it.shortName.equals(existingShortName, ignoreCase = true))
                }
                target.webApps.add(newApp)
                val menuButton = when {
                    bindAsMenuButton -> MiniAppMenuButtonConfig(enabled = true, title = newApp.title.take(16), url = newApp.url)
                    existing != null && config.menuButton.url == existing.url -> config.menuButton.copy(enabled = false, url = "")
                    else -> config.menuButton
                }
                target.miniAppUrl = newApp.url
                target.miniAppTitle = newApp.title
                target.miniAppShortName = newApp.shortName
                val mainApp = if (!config.mainApp.enabled || config.mainApp.url == existing?.url) {
                    MiniAppMainAppConfig(enabled = true, url = newApp.url, launchMode = MiniAppLaunchMode.fromRaw(launchMode))
                } else {
                    config.mainApp
                }
                val directLinks = if (existing != null && existing.url != newApp.url) {
                    config.directLinks.map { link ->
                        if (link.targetUrl == existing.url) link.copy(targetUrl = newApp.url) else link
                    }
                } else {
                    config.directLinks
                }
                target.writeMiniAppConfig(config.copy(menuButton = menuButton, mainApp = mainApp, directLinks = directLinks))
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
