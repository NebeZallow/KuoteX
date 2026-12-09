package com.example.ui.bot

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotGame
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import java.util.UUID

@Composable
fun BfLoginWidgetScreen(bot: CustomBot) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ext = remember(bot.id, bot.extendedConfigJson) { bot.readExtendedConfig() }
    var domainInput by remember(bot.id, bot.domain) { mutableStateOf(bot.domain.orEmpty()) }
    val oidc = ext.oidcConfig
    var androidPkg by remember(bot.id, oidc.androidPackage) { mutableStateOf(oidc.androidPackage) }
    var iosBundle by remember(bot.id, oidc.iosBundleId) { mutableStateOf(oidc.iosBundleId) }
    var redirectInput by remember(bot.id, oidc.redirectUris) { mutableStateOf(oidc.redirectUris.joinToString("\n")) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { BfSectionHeader("Legacy Widget") }
        item {
            BfCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BfOutlinedField(value = domainInput, onValueChange = { domainInput = it }, label = "Website Domain", placeholder = "example.com")
                    Button(
                        onClick = {
                            val norm = BotFatherProtocol.normalizeDomain(domainInput)
                            if (domainInput.isNotBlank() && norm == null) {
                                Toast.makeText(context, "Неверный домен", Toast.LENGTH_SHORT).show()
                            } else {
                                BotRegistry.updateCustomBot(bot.id) { it.domain = norm }
                                Toast.makeText(context, "Домен сохранён", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                    ) { Text("Update Domain", color = Color.White) }
                }
            }
        }

        item { BfSectionHeader("OAuth 2.0 / OIDC") }
        item {
            BfCard {
                BfToggleRow(
                    title = "Enable OIDC",
                    checked = oidc.enabled,
                    onCheckedChange = { enabled ->
                        val nextOidc = if (enabled && oidc.clientId.isBlank()) {
                            oidc.copy(
                                enabled = true,
                                clientId = "${if (bot.numericId > 0) bot.numericId else 100000L}",
                                clientSecret = "sec_${UUID.randomUUID().toString().replace("-", "").take(24)}"
                            )
                        } else oidc.copy(enabled = enabled)
                        BotRegistry.updateCustomBot(bot.id) { it.writeExtendedConfig(ext.copy(oidcConfig = nextOidc)) }
                    }
                )
                if (oidc.enabled) {
                    BfDivider()
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Client ID: ${oidc.clientId}", color = BfPalette.TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { clipboard.setText(AnnotatedString(oidc.clientId)) }) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = BfPalette.BlueLight, modifier = Modifier.size(18.dp))
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Secret: ${oidc.clientSecret.take(10)}••••", color = BfPalette.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = {
                                val next = oidc.copy(clientSecret = "sec_${UUID.randomUUID().toString().replace("-", "").take(24)}")
                                BotRegistry.updateCustomBot(bot.id) { it.writeExtendedConfig(ext.copy(oidcConfig = next)) }
                            }) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = BfPalette.Orange, modifier = Modifier.size(18.dp))
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("RS256", "ES256", "EdDSA", "ES256K").forEach { alg ->
                                FilterChip(
                                    selected = oidc.signingAlgorithm == alg,
                                    onClick = {
                                        BotRegistry.updateCustomBot(bot.id) { it.writeExtendedConfig(ext.copy(oidcConfig = oidc.copy(signingAlgorithm = alg))) }
                                    },
                                    label = { Text(alg, fontSize = 11.sp) }
                                )
                            }
                        }
                        BfOutlinedField(value = redirectInput, onValueChange = { redirectInput = it }, label = "Redirect URIs", singleLine = false, minLines = 2)
                        BfOutlinedField(value = androidPkg, onValueChange = { androidPkg = it }, label = "Android Package")
                        BfOutlinedField(value = iosBundle, onValueChange = { iosBundle = it }, label = "iOS Bundle ID")
                        Button(
                            onClick = {
                                val uris = redirectInput.lines().map { it.trim() }.filter { it.isNotBlank() }
                                BotRegistry.updateCustomBot(bot.id) {
                                    it.writeExtendedConfig(ext.copy(oidcConfig = oidc.copy(redirectUris = uris, androidPackage = androidPkg.trim(), iosBundleId = iosBundle.trim())))
                                }
                                Toast.makeText(context, "OIDC настройки сохранены", Toast.LENGTH_SHORT).show()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                        ) { Text("Save OIDC", color = Color.White) }
                    }
                }
            }
        }
    }
}

@Composable
fun BfServerlessScreen(bot: CustomBot) {
    val ext = remember(bot.id, bot.extendedConfigJson) { bot.readExtendedConfig() }
    var codeInput by remember(bot.id, bot.code) { mutableStateOf(bot.code) }
    var webhookInput by remember(bot.id, bot.webhookUrl) { mutableStateOf(bot.webhookUrl.orEmpty()) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { BfSectionHeader("Serverless (beta)") }
        item {
            BfCard {
                BfToggleRow("Enable Serverless Runtime", checked = ext.serverlessEnabled, onCheckedChange = { enabled ->
                    BotRegistry.updateCustomBot(bot.id) { it.writeExtendedConfig(ext.copy(serverlessEnabled = enabled)) }
                })
                BfDivider()
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BfOutlinedField(value = webhookInput, onValueChange = { webhookInput = it }, label = "Webhook Endpoint", placeholder = "https://...")
                    BfOutlinedField(value = codeInput, onValueChange = { codeInput = it }, label = "Cloud Handler Script", singleLine = false, minLines = 5)
                    Button(
                        onClick = {
                            BotRegistry.updateCustomBot(bot.id) {
                                it.code = codeInput
                                it.webhookUrl = webhookInput.trim().ifBlank { null }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                    ) { Text("Deploy Handler", color = Color.White) }
                }
            }
        }
    }
}

@Composable
fun BfGamesScreen(bot: CustomBot) {
    val context = LocalContext.current
    var showCreate by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { BfSectionHeader("Games") }
        item {
            BfCard {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { showCreate = true }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = BfPalette.BlueLight)
                    Spacer(Modifier.width(12.dp))
                    Text("Create a New Game", color = BfPalette.BlueLight, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                bot.games.forEach { g ->
                    BfDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(g.title, color = BfPalette.TextPrimary, fontWeight = FontWeight.SemiBold)
                            Text("t.me/${bot.id}?game=${g.shortName}", color = BfPalette.TextSecondary, fontSize = 12.sp)
                        }
                        IconButton(onClick = {
                            BotRegistry.updateCustomBot(bot.id) { target -> target.games.removeAll { it.shortName == g.shortName } }
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = BfPalette.Red)
                        }
                    }
                }
            }
        }
    }
    if (showCreate) {
        var title by remember { mutableStateOf("") }
        var shortName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = BfPalette.Card,
            title = { Text("New HTML5 Game", color = BfPalette.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BfOutlinedField(value = title, onValueChange = { title = it }, label = "Title")
                    BfOutlinedField(value = shortName, onValueChange = { shortName = it }, label = "Short Name")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = shortName.trim().lowercase()
                    if (title.isBlank() || !BotFatherProtocol.validateShortName(clean)) {
                        Toast.makeText(context, "Некорректные данные игры", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    BotRegistry.updateCustomBot(bot.id) { target ->
                        target.games.removeAll { it.shortName == clean }
                        target.games.add(BotGame(shortName = clean, title = title.trim()))
                    }
                    showCreate = false
                }) { Text("Create", color = BfPalette.BlueLight) }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun BfPaymentsScreen(bot: CustomBot) {
    val context = LocalContext.current
    val providers = listOf("Stripe", "YooKassa", "Smart Glocal", "Payme", "Click", "SberPay")
    var selectedProvider by remember { mutableStateOf<String?>(null) }
    var tokenInput by remember { mutableStateOf("") }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { BfSectionHeader("Payment Providers") }
        item {
            BfCard {
                providers.forEachIndexed { idx, provider ->
                    if (idx > 0) BfDivider()
                    val connected = bot.paymentProviders.containsKey(provider)
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            selectedProvider = provider
                            tokenInput = bot.paymentProviders[provider].orEmpty()
                        }.padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(provider, color = BfPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        if (connected) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = BfPalette.Green, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Connected", color = BfPalette.Green, fontSize = 12.sp)
                            }
                        } else {
                            Text("Connect", color = BfPalette.BlueLight, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
    if (selectedProvider != null) {
        AlertDialog(
            onDismissRequest = { selectedProvider = null },
            containerColor = BfPalette.Card,
            title = { Text(selectedProvider!!, color = BfPalette.TextPrimary) },
            text = { BfOutlinedField(value = tokenInput, onValueChange = { tokenInput = it }, label = "Provider Token") },
            confirmButton = {
                TextButton(onClick = {
                    val p = selectedProvider!!
                    BotRegistry.updateCustomBot(bot.id) { target ->
                        if (tokenInput.isBlank()) target.paymentProviders.remove(p) else target.paymentProviders[p] = tokenInput.trim()
                        target.paymentProviderToken = target.paymentProviders.values.firstOrNull()
                    }
                    selectedProvider = null
                    Toast.makeText(context, "Провайдер обновлён", Toast.LENGTH_SHORT).show()
                }) { Text("Save", color = BfPalette.BlueLight) }
            },
            dismissButton = { TextButton(onClick = { selectedProvider = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun BfStarsScreen(bot: CustomBot) {
    val ext = remember(bot.id, bot.extendedConfigJson) { bot.readExtendedConfig() }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BfSectionHeader("Telegram Stars")
        BfCard {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Available Balance", color = BfPalette.TextSecondary, fontSize = 13.sp)
                Text("${ext.starsBalance} ★", color = BfPalette.Orange, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("Звёзды начисляются за цифровые товары и платные функции внутри ваших Mini Apps.", color = BfPalette.TextSecondary, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun BfTransferOwnershipScreen(bot: CustomBot, onTransferred: () -> Unit) {
    val context = LocalContext.current
    var targetUsername by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BfSectionHeader("Transfer Ownership")
        BfOutlinedField(value = targetUsername, onValueChange = { targetUsername = it }, label = "New Owner @username", placeholder = "@username")
        Button(
            onClick = {
                val clean = targetUsername.trim().removePrefix("@")
                if (clean.length < 3) {
                    Toast.makeText(context, "Укажите корректный username", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                BotRegistry.updateCustomBot(bot.id) { it.ownerUsername = "@$clean" }
                Toast.makeText(context, "Владелец обновлён: @$clean", Toast.LENGTH_SHORT).show()
                onTransferred()
            },
            enabled = targetUsername.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
        ) {
            Text("Transfer Bot", color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}
