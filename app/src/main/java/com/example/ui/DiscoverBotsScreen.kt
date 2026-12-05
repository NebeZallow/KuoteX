package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.ui.bot.BotCommandDispatchBus
import com.example.ui.bot.BotFatherAvatar
import com.example.ui.bot.TelegramVerifiedBadge
import com.example.ui.botapi.Bot
import com.example.ui.botapi.BotFather
import com.example.ui.botapi.BotRegistry
import com.example.ui.navigation.AppDestinations

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverBotsScreen(viewModel: AppViewModel, navController: NavController) {
    var selectedCategory by remember { mutableStateOf("All") }
    val botsVersion by BotRegistry.botsVersion.collectAsStateWithLifecycle()
    val availableBots = remember(botsVersion) { BotRegistry.getAllBots() }
    val categories = remember(availableBots) {
        listOf("All") + availableBots.map { it.category }.distinct()
    }
    val filteredBots = remember(selectedCategory, availableBots) {
        if (selectedCategory == "All") availableBots else availableBots.filter { it.category == selectedCategory }
    }

    var selectedBot by remember { mutableStateOf<Bot?>(null) }

    if (selectedBot != null) {
        val currentBot = selectedBot!!
        val isBotFatherItem = currentBot is BotFather || currentBot.id.equals("botfather", ignoreCase = true)
        AlertDialog(
            onDismissRequest = { selectedBot = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isBotFatherItem) {
                        BotFatherAvatar(size = 32.dp)
                    } else {
                        Icon(Icons.Filled.SmartToy, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(currentBot.name)
                    if (isBotFatherItem) {
                        Spacer(Modifier.width(6.dp))
                        TelegramVerifiedBadge(size = 16.dp)
                    }
                }
            },
            text = {
                Column {
                    Text(currentBot.description, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(currentBot.longDescription)
                    Spacer(Modifier.height(14.dp))
                    Badge(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(
                            currentBot.category,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(4.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val bot = Chat(
                            id = currentBot.id,
                            title = currentBot.name,
                            isBot = true,
                            lastMessage = currentBot.description,
                            unreadCount = 0
                        )
                        viewModel.addBot(bot)
                        selectedBot = null
                        navController.navigate(AppDestinations.chat(bot.id))
                    }
                ) {
                    Text("Открыть чат")
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedBot = null }) {
                    Text("Закрыть")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Каталог ботов") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Featured BotFather Creation Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clickable {
                        BotCommandDispatchBus.dispatch("botfather", "/newbot")
                        navController.navigate(AppDestinations.chat("botfather"))
                    },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, Color(0xFF2AABEE).copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BotFatherAvatar(size = 46.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Создать бота в BotFather", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Spacer(Modifier.width(5.dp))
                            TelegramVerifiedBadge(size = 15.dp)
                        }
                        Text(
                            text = "Токены Bot API, Mini Apps, игры и настройки",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Создать",
                        tint = Color(0xFF2AABEE)
                    )
                }
            }

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categories) { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        label = { Text(category) }
                    )
                }
            }

            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(filteredBots, key = { it.id }) { bot ->
                    val isBotFatherRow = bot is BotFather || bot.id.equals("botfather", ignoreCase = true)
                    ListItem(
                        headlineContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(bot.name, fontWeight = FontWeight.Bold)
                                if (isBotFatherRow) {
                                    Spacer(Modifier.width(5.dp))
                                    TelegramVerifiedBadge(size = 15.dp)
                                }
                            }
                        },
                        supportingContent = { Text(bot.description) },
                        leadingContent = {
                            if (isBotFatherRow) {
                                BotFatherAvatar(size = 48.dp)
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(Color(0xFF2AABEE), Color(0xFF1E6DE8))
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = bot.name.take(1).uppercase().ifBlank { "B" },
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp
                                    )
                                }
                            }
                        },
                        trailingContent = {
                            IconButton(onClick = { selectedBot = bot }) {
                                Icon(Icons.Filled.Info, contentDescription = "Информация", tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                        modifier = Modifier.clickable { selectedBot = bot }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}
