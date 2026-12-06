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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.botapi.BotAdditionalUsername
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot

data class BfLanguageOption(
    val code: String,
    val englishName: String,
    val nativeName: String
)

private val bfLanguageCatalog = listOf(
    BfLanguageOption("ab", "Abkhazian", "аҧсшәа"),
    BfLanguageOption("aa", "Afar", "Afaraf"),
    BfLanguageOption("af", "Afrikaans", "Afrikaans"),
    BfLanguageOption("ak", "Akan", "Akan"),
    BfLanguageOption("sq", "Albanian", "Shqip"),
    BfLanguageOption("am", "Amharic", "አማርኛ"),
    BfLanguageOption("ar", "Arabic", "العربية"),
    BfLanguageOption("an", "Aragonese", "aragonés"),
    BfLanguageOption("hy", "Armenian", "Հայերեն"),
    BfLanguageOption("as", "Assamese", "অসমীয়া"),
    BfLanguageOption("av", "Avaric", "авар мацӀ"),
    BfLanguageOption("ae", "Avestan", "avesta"),
    BfLanguageOption("ay", "Aymara", "aymar aru"),
    BfLanguageOption("az", "Azerbaijani", "Azərbaycan dili"),
    BfLanguageOption("be", "Belarusian", "Беларуская"),
    BfLanguageOption("bn", "Bengali", "বাংলা"),
    BfLanguageOption("bs", "Bosnian", "Bosanski"),
    BfLanguageOption("bg", "Bulgarian", "Български"),
    BfLanguageOption("ca", "Catalan", "Català"),
    BfLanguageOption("zh", "Chinese", "中文"),
    BfLanguageOption("hr", "Croatian", "Hrvatski"),
    BfLanguageOption("cs", "Czech", "Čeština"),
    BfLanguageOption("da", "Danish", "Dansk"),
    BfLanguageOption("nl", "Dutch", "Nederlands"),
    BfLanguageOption("en", "English", "English"),
    BfLanguageOption("et", "Estonian", "Eesti"),
    BfLanguageOption("fi", "Finnish", "Suomi"),
    BfLanguageOption("fr", "French", "Français"),
    BfLanguageOption("ka", "Georgian", "ქართული"),
    BfLanguageOption("de", "German", "Deutsch"),
    BfLanguageOption("el", "Greek", "Ελληνικά"),
    BfLanguageOption("he", "Hebrew", "עברית"),
    BfLanguageOption("hi", "Hindi", "हिन्दी"),
    BfLanguageOption("hu", "Hungarian", "Magyar"),
    BfLanguageOption("id", "Indonesian", "Bahasa Indonesia"),
    BfLanguageOption("it", "Italian", "Italiano"),
    BfLanguageOption("ja", "Japanese", "日本語"),
    BfLanguageOption("kk", "Kazakh", "Қазақ тілі"),
    BfLanguageOption("ko", "Korean", "한국어"),
    BfLanguageOption("ky", "Kyrgyz", "Кыргызча"),
    BfLanguageOption("lv", "Latvian", "Latviešu"),
    BfLanguageOption("lt", "Lithuanian", "Lietuvių"),
    BfLanguageOption("ms", "Malay", "Bahasa Melayu"),
    BfLanguageOption("no", "Norwegian", "Norsk"),
    BfLanguageOption("fa", "Persian", "فارسی"),
    BfLanguageOption("pl", "Polish", "Polski"),
    BfLanguageOption("pt", "Portuguese", "Português"),
    BfLanguageOption("ro", "Romanian", "Română"),
    BfLanguageOption("ru", "Russian", "Русский"),
    BfLanguageOption("sr", "Serbian", "Српски"),
    BfLanguageOption("sk", "Slovak", "Slovenčina"),
    BfLanguageOption("sl", "Slovenian", "Slovenščina"),
    BfLanguageOption("es", "Spanish", "Español"),
    BfLanguageOption("sv", "Swedish", "Svenska"),
    BfLanguageOption("tg", "Tajik", "Тоҷикӣ"),
    BfLanguageOption("th", "Thai", "ไทย"),
    BfLanguageOption("tr", "Turkish", "Türkçe"),
    BfLanguageOption("tk", "Turkmen", "Türkmen"),
    BfLanguageOption("uk", "Ukrainian", "Українська"),
    BfLanguageOption("uz", "Uzbek", "Oʻzbek"),
    BfLanguageOption("vi", "Vietnamese", "Tiếng Việt")
)

@Composable
fun BfChooseLanguageScreen(
    addedLanguageCodes: Set<String>,
    onLanguageSelected: (code: String, englishName: String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        if (query.isBlank()) bfLanguageCatalog
        else {
            val q = query.trim()
            bfLanguageCatalog.filter {
                it.englishName.contains(q, ignoreCase = true) ||
                    it.nativeName.contains(q, ignoreCase = true) ||
                    it.code.equals(q, ignoreCase = true)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Choose language",
                color = BfPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = BfPalette.Card
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = BfPalette.TextSecondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text("Search language", color = BfPalette.TextSecondary, fontSize = 15.sp)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            textStyle = TextStyle(color = BfPalette.TextPrimary, fontSize = 15.sp),
                            cursorBrush = SolidColor(BfPalette.BlueLight),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bf_language_search")
                        )
                    }
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Очистить", tint = BfPalette.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        item {
            BfCard {
                if (filtered.isEmpty()) {
                    Text(
                        text = "Язык не найден",
                        color = BfPalette.TextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    filtered.forEachIndexed { idx, lang ->
                        if (idx > 0) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.75.dp)
                        }
                        val alreadyAdded = addedLanguageCodes.any { it.equals(lang.code, ignoreCase = true) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 58.dp)
                                .clickable { onLanguageSelected(lang.code, lang.englishName) }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag("bf_lang_option_${lang.code}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = lang.englishName,
                                    color = BfPalette.TextPrimary,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 16.sp
                                )
                                Text(
                                    text = lang.nativeName,
                                    color = BfPalette.TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                            if (alreadyAdded) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = "Добавлен",
                                    tint = BfPalette.BlueLight,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BfUsernameScreen(
    bot: CustomBot,
    onAddPremiumUsername: () -> Unit
) {
    val context = LocalContext.current
    val ordered = remember(bot.id, bot.extendedConfigJson) { bot.getOrderedUsernames() }

    fun saveOrder(nextList: List<BotAdditionalUsername>) {
        BotRegistry.updateCustomBot(bot.id) { target ->
            val cfg = target.readExtendedConfig()
            val extras = nextList.filter { !it.username.equals(target.id, ignoreCase = true) }
            val order = nextList.map { it.username }
            target.writeExtendedConfig(cfg.copy(additionalUsernames = extras, usernameOrder = order))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("Username")
                BfCard {
                    Text(
                        text = bot.id,
                        color = BfPalette.TextSecondary,
                        fontSize = 15.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 15.dp)
                    )
                }
                Text(
                    text = "This username cannot be edited.",
                    color = BfPalette.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("Username order")
                BfCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable(onClick = onAddPremiumUsername)
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("bf_add_premium_username_row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Add Premium Username",
                            color = BfPalette.BlueLight,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    ordered.forEachIndexed { index, item ->
                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.75.dp)
                        val isBase = item.username.equals(bot.id, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(BfPalette.Blue),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.Link,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "@${item.username}",
                                color = BfPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )

                            if (!isBase) {
                                Text(
                                    text = if (item.isActive) "active" else "inactive",
                                    color = if (item.isActive) BfPalette.BlueLight else BfPalette.TextSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            val toggled = ordered.map {
                                                if (it.username.equals(item.username, ignoreCase = true)) {
                                                    it.copy(isActive = !it.isActive)
                                                } else it
                                            }
                                            saveOrder(toggled)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                        .testTag("bf_toggle_username_${item.username}")
                                )
                            } else {
                                Text(
                                    text = "active",
                                    color = BfPalette.TextSecondary,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                            }

                            if (ordered.size > 1) {
                                if (index > 0) {
                                    IconButton(
                                        onClick = {
                                            val mutable = ordered.toMutableList()
                                            val cur = mutable.removeAt(index)
                                            mutable.add(index - 1, cur)
                                            saveOrder(mutable)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.ArrowUpward,
                                            contentDescription = "Выше",
                                            tint = BfPalette.TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                if (index < ordered.lastIndex) {
                                    IconButton(
                                        onClick = {
                                            val mutable = ordered.toMutableList()
                                            val cur = mutable.removeAt(index)
                                            mutable.add(index + 1, cur)
                                            saveOrder(mutable)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.ArrowDownward,
                                            contentDescription = "Ниже",
                                            tint = BfPalette.TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            if (!isBase) {
                                IconButton(
                                    onClick = {
                                        saveOrder(ordered.filterNot { it.username.equals(item.username, ignoreCase = true) })
                                        Toast.makeText(context, "@${item.username} отвязан", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = "Удалить username",
                                        tint = BfPalette.Red,
                                        modifier = Modifier.size(17.dp)
                                    )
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
fun BfAddPremiumUsernameScreen(
    bot: CustomBot,
    onAdded: () -> Unit
) {
    val context = LocalContext.current
    var rawUsername by remember { mutableStateOf("") }

    val (formatValid, cleaned) = remember(rawUsername) {
        BotFatherProtocol.validatePremiumBotUsername(rawUsername)
    }
    val alreadyTaken = remember(cleaned, bot.id) {
        cleaned != null && (
            cleaned.equals(bot.id, ignoreCase = true) ||
                BotRegistry.isUsernameTaken(cleaned)
            )
    }
    val canSubmit = formatValid && cleaned != null && !alreadyTaken

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BfSectionHeader("New Username")

            BfCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "t.me/",
                        color = BfPalette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (rawUsername.isEmpty()) {
                            Text(
                                text = "username_app",
                                color = BfPalette.TextSecondary.copy(alpha = 0.65f),
                                fontSize = 15.sp
                            )
                        }
                        BasicTextField(
                            value = rawUsername,
                            onValueChange = { rawUsername = it.replace(" ", "") },
                            textStyle = TextStyle(color = BfPalette.TextPrimary, fontSize = 15.sp),
                            cursorBrush = SolidColor(BfPalette.BlueLight),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bf_premium_username_input")
                        )
                    }
                }
            }

            if (rawUsername.isNotBlank()) {
                val (statusText, statusColor) = when {
                    alreadyTaken -> "Sorry, this username is already taken." to BfPalette.Red
                    formatValid && cleaned != null -> "t.me/$cleaned is available." to BfPalette.Green
                    else -> "Must be 5–32 chars and end in 'app', 'agent', 'ai' or 'game'." to BfPalette.Red
                }
                Text(
                    text = statusText,
                    color = statusColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            Text(
                text = "You can link one premium username ending in 'app', 'agent', 'ai' or 'game' to this bot. The username will work as long as your Telegram Premium subscription is active.",
                color = BfPalette.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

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
                        val validUsername = cleaned ?: return@Button
                        BotRegistry.updateCustomBot(bot.id) { target ->
                            val cfg = target.readExtendedConfig()
                            val nextExtras = cfg.additionalUsernames
                                .filterNot { it.username.equals(validUsername, ignoreCase = true) } +
                                BotAdditionalUsername(username = validUsername, isPremium = true, isActive = true)
                            val nextOrder = (listOf(validUsername) + cfg.usernameOrder.filterNot {
                                it.equals(validUsername, ignoreCase = true)
                            } + target.id).distinctBy { it.lowercase() }
                            target.writeExtendedConfig(
                                cfg.copy(
                                    additionalUsernames = nextExtras,
                                    usernameOrder = nextOrder
                                )
                            )
                        }
                        Toast.makeText(context, "Username @$validUsername добавлен", Toast.LENGTH_SHORT).show()
                        onAdded()
                    },
                    enabled = canSubmit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("bf_add_premium_username_submit"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BfPalette.Blue,
                        disabledContainerColor = BfPalette.Blue.copy(alpha = 0.35f)
                    )
                ) {
                    Text(
                        text = "Add Premium Username",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                }
            }
        }
    }
}
