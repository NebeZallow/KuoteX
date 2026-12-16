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

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.DirectoryPage
import com.example.data.DirectoryStatus
import com.example.data.FirestoreUserDirectory
import com.example.data.safeCurrentFirebaseUser

@Composable
internal fun WalletSheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = walletPanel, contentColor = Color.White, dragHandle = null) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(18.dp, 12.dp, 18.dp, 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                IconButton(close) { Icon(Icons.Filled.Close, "Закрыть", tint = walletHint) }
            }
            content()
        }
    }
}

@Composable
internal fun PackagesSheet(catalog: StarsCatalog, giftId: String?, giftName: String, close: () -> Unit, buy: (StarsRequest) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var custom by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf("") }
    WalletSheet("Выберите количество", close) {
        if (giftId != null) Text("Получатель · $giftName\nID $giftId", color = walletLink)
        Text("Далее в KuoteX Stars Bot вы выберете способ оплаты.", color = walletHint, fontSize = 14.sp, lineHeight = 18.sp)
        if (custom) {
            OutlinedTextField(input, { input = if (it.length <= 24) it else "" },
                Modifier.fillMaxWidth().testTag("stars-custom"), label = { Text("От 50 до 10 000") },
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedLabelColor = walletLink, unfocusedLabelColor = walletHint, focusedBorderColor = walletLink, cursorColor = walletLink),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            val count = parseStarQuantity(input)
            WalletButton(if (count == null) "Введите количество" else "Перейти в бот  ·  ${catalog.price(count)}", count != null) {
                if (count != null) buy(StarsRequest.Buy(count, giftId))
            }
            TextButton({ custom = false }) { Text("Вернуться к пакетам", color = walletLink) }
        } else {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(walletBg)) {
                catalog.choices(expanded)
                    .forEachIndexed { index, pack ->
                        if (index > 0) HorizontalDivider(Modifier.padding(start = 48.dp), color = walletPanel)
                        Row(Modifier.fillMaxWidth().testTag("stars-pack-${pack.quantity}").clickable(role = Role.Button) {
                            buy(StarsRequest.Buy(pack.quantity, giftId))
                        }.padding(horizontal = 13.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            GoldStar(Modifier.size(23.dp))
                            Text(starLabel(pack.quantity), Modifier.weight(1f).padding(horizontal = 10.dp), fontWeight = FontWeight.SemiBold)
                            Text(pack.price, color = walletHint, fontSize = 14.sp)
                        }
                    }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ expanded = !expanded }) { Text(if (expanded) "Свернуть" else "Все варианты", color = walletLink) }
                TextButton({ custom = true }) { Text("Своё количество", color = walletLink) }
            }
        }
    }
}

@Composable
internal fun RecipientSheet(contacts: List<Contact>, close: () -> Unit, select: (String, String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val page by remember(query) { FirestoreUserDirectory.search(query) }.collectAsStateWithLifecycle(initialValue = DirectoryPage())
    val matches = contacts.filter { it.name.contains(query.trim(), true) }.map { it.id to it.name }
    val recipients = (page.users.map { it.id to "${it.displayName}  ${it.username}" } + matches)
        .distinctBy { it.first }.filter { it.first.matches(Regex("[a-zA-Z0-9_-]{1,128}")) }.take(50)
    WalletSheet("Подарить звёзды", close) {
        OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Имя или @username", color = walletHint) },
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                focusedBorderColor = walletLink, cursorColor = walletLink))
        Text("Покупка для другого аккаунта. Ваши звёзды останутся на балансе.", color = walletHint, fontSize = 14.sp)
        if (page.status == DirectoryStatus.LOADING) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (recipients.isEmpty() && page.status != DirectoryStatus.LOADING) {
            Text(when {
                query.isBlank() -> "Введите имя пользователя KuoteX для поиска."
                page.status == DirectoryStatus.UNAVAILABLE -> "Поиск временно недоступен."
                else -> "Пользователи не найдены"
            }, color = walletHint)
        }
        recipients.forEach { (uid, name) ->
            Row(Modifier.fillMaxWidth().clickable { select(uid, name) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AccountCircle, null, Modifier.size(38.dp), tint = walletLink)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(name, fontWeight = FontWeight.Medium)
                    Text("ID $uid", color = walletHint, fontSize = 12.sp)
                }
                Icon(Icons.Filled.ChevronRight, null, tint = walletHint)
            }
        }
    }
}

@Composable
private fun Detail(label: String, value: String, copy: Boolean = false) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = walletHint, modifier = Modifier.weight(.40f), fontSize = 14.sp)
        Text(value, modifier = Modifier.weight(.60f), fontSize = 14.sp, lineHeight = 18.sp, textAlign = TextAlign.End)
        if (copy) IconButton({
            clipboard.setText(AnnotatedString(value))
            Toast.makeText(context, "Скопировано", Toast.LENGTH_SHORT).show()
        }) { Icon(Icons.Filled.ContentCopy, "Скопировать $label", tint = walletLink, modifier = Modifier.size(20.dp)) }
    }
}

@Composable
internal fun ReceiptSheet(row: StarsOperation, close: () -> Unit) {
    WalletSheet(row.title, close) {
        GoldStar(Modifier.align(Alignment.CenterHorizontally).size(68.dp))
        Text("${row.signedAmount} ★", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally),
            color = if (row.delta > 0) walletGreen else walletRed)
        Detail("Сервис", row.service)
        row.payment?.let { Detail("Оплачено", it) }
        row.otherParty?.let { Detail(if (row.delta > 0) "От кого" else "Получатель", it) }
        Detail("Дата", vipDate(row.date))
        Detail("ID операции", row.id, true)
        WalletButton("Готово", click = close)
    }
}

@Composable
internal fun StarsPaymentSheet(uid: String, orderId: String, onClose: () -> Unit, onWallet: () -> Unit) {
    var order by remember(uid, orderId) { mutableStateOf<StarsOrder?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var opened by rememberSaveable(uid, orderId) { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    DisposableEffect(owner, orderId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && opened) refresh++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(uid, orderId, refresh) {
        busy = true
        error = null
        try { order = StarsCheckout.status(uid, orderId) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = StarsCheckout.error(e) }
        finally { busy = false }
    }
    val current = order
    WalletSheet(if (current?.paid == true) "Звёзды зачислены" else "Покупка звёзд", onClose) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = walletLink)
        error?.let { Text(it, color = walletRed) }
        if (current != null) {
            PaymentSummary(current, busy || error != null, opened) {
                if (safeCurrentFirebaseUser()?.uid == uid) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(current.url))) }
                        .onSuccess { opened = true }
                        .onFailure { Toast.makeText(context, "Не удалось открыть страницу оплаты", Toast.LENGTH_SHORT).show() }
                }
            }
        }
        if (current?.paid == true) WalletButton("Открыть кошелёк", click = onWallet)
        else TextButton({ refresh++ }, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Проверить оплату", color = walletLink)
        }
    }
}

@Composable
internal fun ColumnScope.PaymentSummary(order: StarsOrder, disabled: Boolean, opened: Boolean, onPay: () -> Unit) {
    val invoice = order.invoice
    GoldStar(Modifier.align(Alignment.CenterHorizontally).size(70.dp))
    Text(starLabel(invoice.quantity), fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally))
    Detail("Получатель", invoice.recipient?.let { "ID $it" } ?: "Мой кошелёк")
    Detail("Способ оплаты", vipProviders.getValue(invoice.provider))
    Detail(if (order.paid) "Оплачено" else "Итого", invoice.price)
    if (order.paid) return
    if (order.expired) {
        Text("Срок ссылки истёк. Если вы уже оплатили счёт, проверьте его статус.", color = walletHint)
        return
    }
    if (invoice.provider == "kofi") {
        Text("Внесите ровно ${invoice.price} одним платежом. Вставьте только этот код в поле Message и сделайте сообщение приватным.",
            color = walletHint, fontSize = 14.sp)
        Detail("Код Ko-fi", "KX-${invoice.id}", true)
    }
    if (opened) Text("Ждём подтверждения. Если вы уже заплатили, не оплачивайте счёт повторно.", color = walletLink)
    Text("Разовый платёж. Звёзды поступят получателю после подтверждения сервиса.", color = walletHint, fontSize = 14.sp)
    WalletButton(if (opened) "Вернуться к оплате" else "Оплатить ${invoice.price} ↗", !disabled, onPay)
}
