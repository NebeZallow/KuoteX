@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.ui.stars

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.ui.AppViewModel
import com.example.ui.SettingsListItem
import com.example.ui.Contact
import com.example.ui.botapi.*
import com.example.ui.navigation.AppDestinations
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

import com.example.data.safeAuthStateFlow
import com.example.data.safeCurrentFirebaseUser

internal val walletBg = Color(0xFF121620)
internal val walletPanel = Color(0xFF202636)
internal val walletHint = Color(0xFFB1BCD1)
internal val walletLink = Color(0xFF99B6FF)
internal val walletBlue = Color(0xFF496ECD)
internal val walletGreen = Color(0xFF62D7A2)
internal val walletRed = Color(0xFFFF8C87)
internal val panelShape = RoundedCornerShape(20.dp)

@Composable
internal fun StarsEntry(nav: NavController) {
    SettingsListItem(
        icon = {
            Box(Modifier.size(36.dp).background(Color(0xFFDD7C17), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Star, null, Modifier.size(24.dp), tint = Color.White)
            }
        },
        title = "Звёзды",
        onClick = { nav.navigate(AppDestinations.BUY_STARS) { launchSingleTop = true } }
    )
}

@Composable
fun BuyStarsScreen(viewModel: AppViewModel, navController: NavController) {
    val active by viewModel.activeAccount.collectAsStateWithLifecycle()
    val auth by remember { safeAuthStateFlow() }.collectAsStateWithLifecycle(initialValue = safeCurrentFirebaseUser())
    val uid = auth?.takeIf { !it.isAnonymous && it.uid == active?.id }?.uid
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val catalog = remember { StarsCatalog.get(context) }
    key(uid) {
        val scope = rememberCoroutineScope()
        var limit by rememberSaveable { mutableLongStateOf(50L) }
        var retry by remember { mutableIntStateOf(0) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        val wallet = if (uid == null) StarsWallet(error = "Войдите в аккаунт KuoteX для покупки и просмотра операций.")
        else remember(uid, limit, retry) { observeWallet(uid, limit) }
            .collectAsStateWithLifecycle(initialValue = StarsWallet()).value

        StarsContent(wallet, catalog, contacts.filter { it.isRegistered && it.id != uid }, busy, error,
            onBack = { navController.popBackStack() },
            onRetry = { retry++; error = null },
            onMore = { limit += 50 },
            onGifts = { navController.navigate(AppDestinations.giftsMarketplace()) },
            onRequest = { request ->
                if (uid != null && !busy) {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            viewModel.prepareStarsChat(uid, request)
                            if (uid == safeCurrentFirebaseUser()?.uid && viewModel.activeAccount.value?.id == uid) {
                                navController.navigate(AppDestinations.chat(STARS_BOT_ID)) { launchSingleTop = true }
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) {
                            error = if (e.message == "BOT_BLOCKED") "Разблокируйте KuoteX Stars Bot в списке чатов."
                                else "Не удалось открыть бота. Проверьте вход в аккаунт и повторите попытку."
                        } finally { busy = false }
                    }
                }
            })
    }
}

@Composable
internal fun StarsContent(
    state: StarsWallet, catalog: StarsCatalog, contacts: List<Contact> = emptyList(),
    busy: Boolean = false, error: String? = null, onBack: () -> Unit = {},
    onRetry: () -> Unit = {}, onMore: () -> Unit = {}, onGifts: () -> Unit = {},
    onRequest: (StarsRequest) -> Unit
) {
    var tab by rememberSaveable { mutableStateOf(HistoryTab.All) }
    var receipt by rememberSaveable { mutableStateOf<String?>(null) }
    var sheet by rememberSaveable { mutableStateOf("") }
    var giftId by rememberSaveable { mutableStateOf<String?>(null) }
    var giftName by rememberSaveable { mutableStateOf("") }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val rows = remember(state.history, tab) { state.filtered(tab) }
    val enabled = state.balance != null && !busy
    val scope = rememberCoroutineScope()
    val compact by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    fun select(recipient: String? = null, title: String = "") {
        giftId = recipient
        giftName = title
        sheet = "buy"
    }
    Scaffold(containerColor = walletBg, contentColor = Color.White,
        topBar = {
            Row(Modifier.fillMaxWidth().statusBarsPadding().height(54.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                Text("Звёзды", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                if (compact && state.balance != null) {
                    TextButton({ scope.launch { list.animateScrollToItem(0) } }) {
                        GoldStar(Modifier.size(18.dp))
                        Text("  ${formatQuantity(state.balance)}", color = Color.White)
                    }
                }
                IconButton({ sheet = "help" }) { Icon(Icons.Filled.Info, "О звёздах", tint = walletHint) }
            }
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize().testTag("wallet-scroll"),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            item(key = "hero") {
                GoldStar(Modifier.fillMaxWidth().height(147.dp), animate = true)
                Text("Звёзды KuoteX", fontWeight = FontWeight.Bold, fontSize = 24.sp)
                Text("Внутренняя валюта для подарков\nи платных публикаций", color = walletHint, fontSize = 14.sp,
                    lineHeight = 19.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 5.dp, bottom = 18.dp))
            }
            item(key = "balance") {
                Column(Modifier.fillMaxWidth().background(walletPanel, panelShape).padding(16.dp, 18.dp, 16.dp, 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        GoldStar(Modifier.size(33.dp))
                        Text(state.balance?.let(::formatQuantity) ?: "—", fontWeight = FontWeight.Bold,
                            fontSize = 34.sp, modifier = Modifier.testTag("buy_stars_balance_text"))
                    }
                    Text(if (state.cached) "Баланс из кеша" else "Ваш баланс", color = walletHint, fontSize = 13.sp)
                    Spacer(Modifier.height(16.dp))
                    WalletButton(if (busy) "Открываем бота…" else "Купить звёзды", enabled) { select() }
                    TextButton({ sheet = "gift" }, enabled = enabled) {
                        Icon(Icons.Filled.CardGiftcard, null, Modifier.size(18.dp), tint = walletLink)
                        Text("Подарить звёзды", modifier = Modifier.padding(start = 8.dp), color = walletLink)
                    }
                }
            }
            if (error != null || state.error != null) item {
                Text(error ?: state.error.orEmpty(), color = walletRed, fontSize = 14.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
                TextButton(onRetry) { Text("Обновить", color = walletLink) }
            }
            item {
                Row(Modifier.padding(top = 12.dp).fillMaxWidth().clip(panelShape).background(walletPanel)
                    .clickable(enabled = enabled, role = Role.Button) { onRequest(StarsRequest.Choose) }.padding(15.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).background(Color(0xFF334A84), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.SmartToy, null, tint = Color(0xFFBAD1FF))
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("KuoteX Stars Bot", fontWeight = FontWeight.SemiBold)
                        Text("Выбрать количество в чате", color = walletHint, fontSize = 13.sp)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = walletHint)
                }
            }
            if (state.invoices.isNotEmpty()) {
                item { SectionTitle("Счета без подтверждения") }
                items(state.invoices, key = { "invoice_" + it.id }) { invoice ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(panelShape).background(walletPanel)
                        .clickable(enabled = !busy) { onRequest(StarsRequest.Check(invoice.id)) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${starLabel(invoice.quantity)}  ·  ${invoice.price}", fontWeight = FontWeight.Medium)
                            Text("${vipProviders[invoice.provider]}  ·  ${vipDate(invoice.created)}", color = walletHint, fontSize = 12.sp)
                            if (invoice.recipient != null) Text("В подарок", color = walletLink, fontSize = 12.sp)
                        }
                        Text("Проверить", color = walletLink, fontSize = 14.sp)
                    }
                }
            }
            item(key = "filters") {
                SectionTitle("История")
                Row(Modifier.fillMaxWidth().background(walletPanel, CircleShape).padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    HistoryTab.entries.forEach { choice ->
                        val selected = tab == choice
                        Text(choice.label, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium, fontSize = 12.sp,
                            color = if (selected) Color.White else walletHint,
                            modifier = Modifier.weight(1f).clip(CircleShape)
                                .background(if (selected) Color(0xFF3B4969) else Color.Transparent)
                                .clickable(role = Role.Tab) { tab = choice }.padding(vertical = 9.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            if (rows.isEmpty()) item {
                Text(when {
                    state.error != null && !state.ready -> "История недоступна"
                    !state.ready -> "Загружаем операции…"
                    tab == HistoryTab.Credits -> "Нет зачислений"
                    tab == HistoryTab.Debits -> "Нет списаний"
                    else -> "Здесь появятся ваши операции"
                }, color = walletHint, modifier = Modifier.padding(22.dp), fontSize = 14.sp)
            }
            items(rows, key = { "operation_" + it.id }) { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 3.dp).clip(RoundedCornerShape(14.dp))
                    .background(walletPanel).clickable { receipt = row.id }.padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).background(Color(0xFF31394F), CircleShape), contentAlignment = Alignment.Center) {
                        if (row.delta > 0) GoldStar(Modifier.size(26.dp))
                        else Icon(Icons.Filled.CardGiftcard, null, tint = walletLink)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(row.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        Text("${row.service} · ${vipDate(row.date)}", color = walletHint, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                    Text(row.signedAmount, color = if (row.delta > 0) walletGreen else walletRed, fontWeight = FontWeight.Bold)
                    GoldStar(Modifier.padding(start = 4.dp).size(17.dp))
                }
            }
            if (state.more) item { TextButton(onMore) { Text("Показать ещё", color = walletLink) } }
        }
    }
    when (sheet) {
        "buy" -> PackagesSheet(catalog, giftId, giftName, { sheet = "" }) {
            sheet = ""
            onRequest(it)
        }
        "gift" -> RecipientSheet(contacts, { sheet = "" }) { id, name -> select(id, name) }
        "help" -> WalletSheet("О звёздах", { sheet = "" }) {
            Text("Звёздами можно оплачивать подарки и предложенные публикации в каналах. Покупка в подарок пополняет кошелёк получателя напрямую.")
            Text("Выберите количество и способ оплаты. Перед переходом на страницу сервиса проверьте получателя, сумму и валюту. Подтверждённый платёж появится в истории.")
            Text("Если платёж уже прошёл, откройте счёт в кошельке и нажмите «Проверить». Повторно платить не нужно.", color = walletHint)
            WalletButton("Открыть магазин подарков") { sheet = ""; onGifts() }
        }
    }
    state.history.find { it.id == receipt }?.let { row -> ReceiptSheet(row) { receipt = null } }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, modifier = Modifier.fillMaxWidth().padding(top = 19.dp, bottom = 10.dp, start = 5.dp),
        fontWeight = FontWeight.Bold, fontSize = 17.sp)
}

@Composable
internal fun WalletButton(label: String, enabled: Boolean = true, click: () -> Unit) {
    Button(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        colors = ButtonDefaults.buttonColors(containerColor = walletBlue, contentColor = Color.White,
            disabledContainerColor = Color(0xFF37415A), disabledContentColor = walletHint)) {
        Text(label, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, textAlign = TextAlign.Center)
    }
}
