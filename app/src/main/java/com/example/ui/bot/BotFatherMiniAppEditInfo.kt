package com.example.ui.bot

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.botapi.BotLocalization
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@Immutable
data class BfLocalizationDraft(
    val languageCode: String,
    val languageName: String,
    val name: String,
    val about: String,
    val description: String
)

@Immutable
data class BfEditInfoDraft(
    val botId: String,
    val selectedLang: String = "default",
    val defaultName: String = "",
    val defaultAbout: String = "",
    val defaultDescription: String = "",
    val picUri: String? = null,
    val welcomePicUri: String? = null,
    val localizations: List<BfLocalizationDraft> = emptyList()
) {
    fun currentName(): String {
        return if (selectedLang == "default") defaultName
        else localizations.firstOrNull { it.languageCode == selectedLang }?.name.orEmpty()
    }

    fun currentAbout(): String {
        return if (selectedLang == "default") defaultAbout
        else localizations.firstOrNull { it.languageCode == selectedLang }?.about.orEmpty()
    }

    fun currentDescription(): String {
        return if (selectedLang == "default") defaultDescription
        else localizations.firstOrNull { it.languageCode == selectedLang }?.description.orEmpty()
    }

    fun withFieldValues(name: String? = null, about: String? = null, description: String? = null): BfEditInfoDraft {
        return if (selectedLang == "default") {
            copy(
                defaultName = name ?: defaultName,
                defaultAbout = about ?: defaultAbout,
                defaultDescription = description ?: defaultDescription
            )
        } else {
            val updated = localizations.map { loc ->
                if (loc.languageCode == selectedLang) {
                    loc.copy(
                        name = name ?: loc.name,
                        about = about ?: loc.about,
                        description = description ?: loc.description
                    )
                } else loc
            }
            copy(localizations = updated)
        }
    }

    fun withAddedOrSelectedLanguage(code: String, displayName: String): BfEditInfoDraft {
        val existing = localizations.firstOrNull { it.languageCode.equals(code, ignoreCase = true) }
        return if (existing != null) {
            copy(selectedLang = existing.languageCode)
        } else {
            val created = BfLocalizationDraft(
                languageCode = code,
                languageName = displayName,
                name = defaultName,
                about = defaultAbout,
                description = defaultDescription
            )
            copy(selectedLang = code, localizations = localizations + created)
        }
    }

    fun withoutLanguage(code: String): BfEditInfoDraft {
        val nextLocs = localizations.filterNot { it.languageCode.equals(code, ignoreCase = true) }
        val nextSel = if (selectedLang.equals(code, ignoreCase = true)) "default" else selectedLang
        return copy(selectedLang = nextSel, localizations = nextLocs)
    }

    companion object {
        fun fromBot(bot: CustomBot): BfEditInfoDraft {
            val ext = bot.readExtendedConfig()
            return BfEditInfoDraft(
                botId = bot.id,
                selectedLang = "default",
                defaultName = bot.name,
                defaultAbout = bot.about,
                defaultDescription = bot.description,
                picUri = bot.botPicUri,
                welcomePicUri = bot.descriptionPictureUri,
                localizations = ext.localizations.map {
                    BfLocalizationDraft(
                        languageCode = it.languageCode,
                        languageName = it.languageName,
                        name = it.name,
                        about = it.about,
                        description = it.description
                    )
                }
            )
        }
    }
}

suspend fun copyPickedImageToBotStorage(
    context: Context,
    uri: Uri,
    botId: String,
    kind: String
): String? = withContext(Dispatchers.IO) {
    runCatching {
        val dir = File(context.filesDir, "bot_media").apply { mkdirs() }
        val safeId = botId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outFile = File(dir, "${safeId}_${kind}_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(outFile).use { output ->
                input.copyTo(output)
            }
        } ?: return@runCatching null
        if (outFile.exists() && outFile.length() > 0L) outFile.absolutePath else null
    }.getOrNull()
}

@Composable
fun BfEditInfoScreen(
    bot: CustomBot,
    draft: BfEditInfoDraft,
    onDraftChange: (BfEditInfoDraft) -> Unit,
    onOpenChooseLanguage: () -> Unit,
    onOpenUsername: () -> Unit,
    onUpdated: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showLangMenu by remember { mutableStateOf(false) }

    val botPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val persisted = copyPickedImageToBotStorage(context, uri, bot.id, "avatar") ?: uri.toString()
                onDraftChange(draft.copy(picUri = persisted))
            }
        }
    }
    val welcomePhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val persisted = copyPickedImageToBotStorage(context, uri, bot.id, "welcome") ?: uri.toString()
                onDraftChange(draft.copy(welcomePicUri = persisted))
            }
        }
    }

    val nameInput = draft.currentName()
    val aboutInput = draft.currentAbout()
    val descInput = draft.currentDescription()
    val primaryUsername = remember(bot.id, bot.extendedConfigJson) { bot.getPrimaryUsername() }
    val activeLocLabel = if (draft.selectedLang == "default") {
        "Default"
    } else {
        draft.localizations.firstOrNull { it.languageCode == draft.selectedLang }?.languageName ?: draft.selectedLang
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Avatar + Set New Photo pill
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(86.dp)
                            .clip(CircleShape)
                            .clickable {
                                botPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                            .testTag("bf_edit_bot_avatar"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!draft.picUri.isNullOrBlank()) {
                            AsyncImage(
                                model = draft.picUri,
                                contentDescription = bot.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            BfBotAvatarBadge(bot = bot, size = 86.dp)
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = BfPalette.HeaderPill,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .clickable {
                                    botPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                                .testTag("bf_set_new_photo_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.AddAPhoto,
                                    contentDescription = null,
                                    tint = BfPalette.TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Set New Photo",
                                    color = BfPalette.TextPrimary,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        if (!draft.picUri.isNullOrBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = BfPalette.HeaderPill,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { onDraftChange(draft.copy(picUri = null)) }
                                    .testTag("bf_remove_bot_photo_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Удалить фото",
                                        tint = BfPalette.Red,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Info section header + Default Localization dropdown pill
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BfSectionHeader("Info")
                        Box {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = BfPalette.HeaderPill,
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { showLangMenu = true }
                                    .testTag("bf_localization_selector")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Language,
                                        contentDescription = null,
                                        tint = BfPalette.TextSecondary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = activeLocLabel,
                                        color = BfPalette.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        Icons.Filled.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = BfPalette.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showLangMenu,
                                onDismissRequest = { showLangMenu = false },
                                modifier = Modifier.background(Color(0xFF232E3C))
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Add Localization",
                                            color = BfPalette.BlueLight,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 15.sp
                                        )
                                    },
                                    onClick = {
                                        showLangMenu = false
                                        onOpenChooseLanguage()
                                    }
                                )
                                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                                        ) {
                                            Text(
                                                text = "Default Localization",
                                                color = BfPalette.TextPrimary,
                                                fontSize = 15.sp
                                            )
                                            if (draft.selectedLang == "default") {
                                                Icon(
                                                    Icons.Filled.Check,
                                                    contentDescription = null,
                                                    tint = BfPalette.BlueLight,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        onDraftChange(draft.copy(selectedLang = "default"))
                                        showLangMenu = false
                                    }
                                )
                                draft.localizations.forEach { loc ->
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Text(
                                                    text = loc.languageName,
                                                    color = BfPalette.TextPrimary,
                                                    fontSize = 15.sp,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (draft.selectedLang == loc.languageCode) {
                                                    Icon(
                                                        Icons.Filled.Check,
                                                        contentDescription = null,
                                                        tint = BfPalette.BlueLight,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        onDraftChange(draft.withoutLanguage(loc.languageCode))
                                                    },
                                                    modifier = Modifier.size(24.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Filled.DeleteOutline,
                                                        contentDescription = "Удалить локализацию",
                                                        tint = BfPalette.TextSecondary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        },
                                        onClick = {
                                            onDraftChange(draft.copy(selectedLang = loc.languageCode))
                                            showLangMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Grouped Name & About card matching screenshot
                    BfCard {
                        BfCardTextInput(
                            value = nameInput,
                            onValueChange = { if (it.length <= 64) onDraftChange(draft.withFieldValues(name = it)) },
                            placeholder = "Bot Name",
                            singleLine = true,
                            modifier = Modifier.testTag("bf_edit_info_name")
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.75.dp)
                        BfCardTextInput(
                            value = aboutInput,
                            onValueChange = { if (it.length <= 120) onDraftChange(draft.withFieldValues(about = it)) },
                            placeholder = "About (Optional)",
                            singleLine = false,
                            modifier = Modifier.testTag("bf_edit_info_about")
                        )
                    }

                    Text(
                        text = "People will see this text on the bot's profile page.",
                        color = BfPalette.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            // Username navigation card
            item {
                BfCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .clickable(onClick = onOpenUsername)
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("bf_edit_info_username_row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Username",
                            color = BfPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "@$primaryUsername",
                            color = BfPalette.TextSecondary,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = BfPalette.TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Welcome message section with live "What can this bot do?" preview & Set Welcome Picture
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BfSectionHeader("Welcome message")

                    BfCard {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color(0xFF232F3E),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(16f / 9f)
                                                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 12.dp, bottomEnd = 12.dp))
                                                .background(Color(0xFF2D3D4E))
                                                .clickable {
                                                    welcomePhotoPicker.launch(
                                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                    )
                                                }
                                                .testTag("bf_welcome_picture_box"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (!draft.welcomePicUri.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = draft.welcomePicUri,
                                                    contentDescription = "Welcome picture",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                Surface(
                                                    shape = CircleShape,
                                                    color = Color.Black.copy(alpha = 0.55f),
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(8.dp)
                                                        .size(34.dp)
                                                        .clip(CircleShape)
                                                        .clickable {
                                                            onDraftChange(draft.copy(welcomePicUri = null))
                                                        }
                                                        .testTag("bf_remove_welcome_pic_btn")
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            Icons.Filled.Close,
                                                            contentDescription = "Удалить картинку",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            } else {
                                                Canvas(modifier = Modifier.fillMaxSize()) {
                                                    val strokeWidth = 1.4.dp.toPx()
                                                    val dash = 4.dp.toPx()
                                                    val gap = 3.dp.toPx()
                                                    drawRoundRect(
                                                        color = Color(0xFF4B76A4),
                                                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                                                        style = Stroke(
                                                            width = strokeWidth,
                                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, gap), 0f)
                                                        )
                                                    )
                                                }
                                                Icon(
                                                    Icons.Outlined.AddAPhoto,
                                                    contentDescription = "Добавить приветственное фото",
                                                    tint = Color(0xFF4299E1),
                                                    modifier = Modifier.size(32.dp)
                                                )
                                            }
                                        }

                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                        ) {
                                            Text(
                                                text = "What can this bot do?",
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp
                                            )
                                            if (descInput.isNotBlank()) {
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = descInput,
                                                    color = BfPalette.TextPrimary,
                                                    fontSize = 14.sp,
                                                    lineHeight = 19.sp
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(14.dp))

                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = BfPalette.HeaderPill,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .clickable {
                                            welcomePhotoPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        }
                                        .testTag("bf_set_welcome_pic_btn")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.AddAPhoto,
                                            contentDescription = null,
                                            tint = BfPalette.TextPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Set Welcome Picture",
                                            color = BfPalette.TextPrimary,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.75.dp)

                            BfCardTextInput(
                                value = descInput,
                                onValueChange = { if (it.length <= 512) onDraftChange(draft.withFieldValues(description = it)) },
                                placeholder = "Enter bot description",
                                singleLine = false,
                                modifier = Modifier.testTag("bf_edit_info_description")
                            )
                        }
                    }

                    Text(
                        text = "Upload a photo for the bot's start page, 640x360 pixels. You can also use a GIF animation, 320x180, 640x360 or 960x540 pixels.",
                        color = BfPalette.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    Text(
                        text = "People will see the description and image when they open a chat with your bot, in a block titled 'What can this bot do?'.",
                        color = BfPalette.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }

        // Sticky bottom Update button
        Surface(
            color = BfPalette.Bg,
            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.06f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Button(
                    onClick = {
                        val finalDefaultName = draft.defaultName.trim().ifBlank { bot.name }
                        BotRegistry.updateCustomBot(bot.id) { target ->
                            target.botPicUri = draft.picUri
                            target.descriptionPictureUri = draft.welcomePicUri
                            target.name = finalDefaultName
                            target.about = draft.defaultAbout.trim()
                            target.description = draft.defaultDescription.trim()
                            target.longDescription = draft.defaultDescription.trim()

                            val currentCfg = target.readExtendedConfig()
                            val savedLocs = draft.localizations.map { loc ->
                                BotLocalization(
                                    languageCode = loc.languageCode,
                                    languageName = loc.languageName,
                                    name = loc.name.trim(),
                                    about = loc.about.trim(),
                                    description = loc.description.trim()
                                )
                            }
                            target.writeExtendedConfig(currentCfg.copy(localizations = savedLocs))
                        }
                        Toast.makeText(context, "Информация обновлена", Toast.LENGTH_SHORT).show()
                        onUpdated()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("bf_edit_info_update_btn"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                ) {
                    Text(
                        text = "Update",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun BfCardTextInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                color = BfPalette.TextSecondary.copy(alpha = 0.72f),
                fontSize = 15.sp
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(
                color = BfPalette.TextPrimary,
                fontSize = 15.sp,
                lineHeight = 21.sp
            ),
            cursorBrush = SolidColor(BfPalette.BlueLight),
            singleLine = singleLine,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
