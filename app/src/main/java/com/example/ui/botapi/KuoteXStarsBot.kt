package com.example.ui.botapi

import com.example.botapi.BotApiMoshi
import com.example.botapi.InlineKeyboardButton
import com.example.botapi.InlineKeyboardMarkup
import com.example.data.FirestoreClientProvider
import com.example.data.MessengerRepository
import com.example.data.safeCurrentFirebaseUser
import com.example.di.Injector
import com.example.ui.Chat
import com.example.ui.Message
import com.example.ui.stars.*
import com.example.utils.MessageSanitizer
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.net.URI
import java.util.UUID

internal data class StarsOrder(val invoice: StarInvoice, val paid: Boolean, val url: String, val expired: Boolean)

internal object StarsCheckout {
    suspend fun create(uid: String, request: StarsRequest.Buy, provider: String, key: String): StarsOrder {
        require(request.quantity in quantityRange && provider in vipProviders && key.matches(Regex("[a-f0-9]{32}")))
        val body = JSONObject().put("stars", request.quantity).put("provider", provider)
            .put("key", key).put("recipient", request.recipient)
        val order = decode(PaymentApi.post(uid, "stars/checkout", body))
        check(order.invoice.quantity == request.quantity && order.invoice.recipient == request.recipient &&
            order.invoice.provider == provider)
        return order
    }

    suspend fun status(uid: String, orderId: String): StarsOrder {
        require(orderId.matches(Regex("[a-f0-9]{32}")))
        return decode(PaymentApi.post(uid, "stars/status", JSONObject().put("id", orderId))).also {
            check(it.invoice.id == orderId)
        }
    }

    internal fun decode(json: JSONObject): StarsOrder {
        val provider = json.getString("provider")
        val id = json.getString("id")
        val count = json.getInt("stars")
        val amount = json.getLong("amount")
        val currency = json.getString("currency")
        val created = json.getLong("createdAt")
        val status = json.getString("status")
        val url = json.getString("url")
        val uri = URI(url)
        check(provider in vipProviders && id.matches(Regex("[a-f0-9]{32}")) && count in quantityRange)
        check(amount > 0 && currency in setOf("RUB", "USD", "EUR") && status in setOf("paid", "pending"))
        check(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null)
        val target = if (json.isNull("giftTo")) null else json.getString("giftTo")
        return StarsOrder(StarInvoice(id, count, provider, formatMoney(amount, currency), target, created),
            status == "paid", url, json.optBoolean("expired", false))
    }

    fun error(e: Exception) = when ((e as? VipFailure)?.reason) {
        "NOT_CONFIGURED" -> "Этот способ оплаты пока не подключён. Выберите другой."
        "AUTH_REQUIRED" -> "Войдите в аккаунт KuoteX."
        "PROFILE_MISSING" -> "Профиль плательщика или получателя ещё не синхронизирован."
        "EXPIRED" -> "Срок ссылки истёк. Если уже оплатили, проверьте прежний счёт."
        "IN_PROGRESS", "RATE_LIMITED" -> "Подождите несколько секунд и повторите запрос."
        "ORDER_NOT_FOUND" -> "Счёт недоступен для этого аккаунта."
        "BALANCE_LIMIT" -> "После покупки баланс превысит допустимый предел."
        "RECIPIENT_UNAVAILABLE" -> "Получатель не может принять столько звёзд. Проверьте аккаунт и количество."
        "INVALID_QUANTITY" -> "Выберите от 50 до 10 000 звёзд."
        else -> "Не удалось получить ответ от сервиса. Если уже оплатили, проверьте прежний счёт."
    }
}

internal fun starsMessagePrefix(uid: String): String =
    "stars_" + UUID.nameUUIDFromBytes(uid.toByteArray(Charsets.UTF_8)).toString() + "_"

internal class KuoteXStarsBot : Bot {
    override val id = STARS_BOT_ID
    override val name = "KuoteX Stars Bot"
    override val description = "Пополнение кошелька «Звёзды»"
    override val longDescription = "Купить звёзды для своего аккаунта или в подарок. Баланс и история доступны в настройках."
    override val category = "Payments & VIP"
    override val commands = listOf(
        BotCommand("start", "Выбрать количество"), BotCommand("buy", "Купить звёзды"),
        BotCommand("balance", "Баланс кошелька"), BotCommand("help", "Помощь с оплатой")
    )
    private val lock = Mutex()
    private val catalog by lazy { StarsCatalog.get(Injector.get().context) }
    private fun row(label: String, callback: String) = listOf(InlineKeyboardButton(label, callbackData = "stars:$callback"))
    private val wallet get() = row("Мой кошелёк", "wallet")

    override suspend fun onMessageReceived(messageText: String, chat: Chat, repository: MessengerRepository) {
        if (chat.id != id) return
        val uid = repository.activeAccountFlow.first()?.id ?: return
        val text = messageText.trim()
        val command = text.takeWhile { !it.isWhitespace() }.lowercase().substringBefore('@')
        when (command) {
            "/balance" -> balance(repository, uid)
            "/help" -> reply(repository, uid, "Выберите пакет или отправьте число от 50 до 10 000. Проверьте сумму, валюту и получателя перед оплатой. Если уже оплатили, нажмите «Проверить оплату» в сообщении со счётом.",
                listOf(row("Выбрать количество", "choose"), wallet))
            else -> {
                val count = parseStarQuantity(if (command == "/buy") text.dropWhile { !it.isWhitespace() } else text)
                if (count != null) offer(repository, uid, StarsRequest.Buy(count))
                else choose(repository, uid)
            }
        }
    }

    internal suspend fun open(repository: MessengerRepository, uid: String, request: StarsRequest) {
        when (request) {
            is StarsRequest.Buy -> offer(repository, uid, request)
            is StarsRequest.Check -> checkPayment(repository, uid, request.order)
            StarsRequest.Choose -> choose(repository, uid)
        }
    }

    private suspend fun choose(repo: MessengerRepository, uid: String, recipient: String? = null, all: Boolean = false) {
        val suffix = recipient?.let { ":$it" }.orEmpty()
        val target = recipient?.let { "Подарок для ID $it\n\n" }.orEmpty()
        val rows = catalog.choices(all)
            .map { row("★  ${starLabel(it.quantity)}  ·  ${it.price}", "pack:${it.quantity}$suffix") }
        val more = if (all) emptyList() else listOf(row("Все варианты", "all$suffix"))
        val hint = if (recipient == null) "\nДля своего количества отправьте число от 50 до 10 000." else ""
        reply(repo, uid, "${target}Выберите количество звёзд.$hint", rows + more + listOf(wallet))
    }

    private suspend fun offer(repo: MessengerRepository, uid: String, request: StarsRequest.Buy) {
        val n = request.quantity
        val recipient = request.recipient
        require(n in quantityRange && (recipient == null ||
            (recipient != uid && recipient.matches(Regex("[A-Za-z0-9_-]{1,128}")))))
        val suffix = recipient?.let { ":$it" }.orEmpty()
        val target = if (recipient == null) "Мой кошелёк" else "Подарок для ID $recipient"
        reply(repo, uid, "★  ${starLabel(n)}   ·   ${catalog.price(n)}\n$target\n\nВыберите способ оплаты. Итоговая сумма и валюта появятся в счёте.",
            vipProviders.map { (code, title) ->
                val key = UUID.randomUUID().toString().replace("-", "")
                row(title, "pay:$n:$code:$key$suffix")
            } + listOf(row("Изменить количество", "all$suffix"), wallet))
    }

    private suspend fun balance(repo: MessengerRepository, uid: String) {
        val text = try {
            check(safeCurrentFirebaseUser()?.uid == uid)
            val snapshot = FirestoreClientProvider.getFirestore().document("users/$uid").get(Source.SERVER).await()
            val value = checkNotNull(snapshot.getLong("balance"))
            "Баланс кошелька   ★  ${formatQuantity(value)}"
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { "Не удалось обновить баланс. Проверьте подключение и вход в аккаунт." }
        reply(repo, uid, text, listOf(row("Купить звёзды", "choose"), wallet))
    }

    override suspend fun onCallbackQuery(callbackData: String, messageId: String, chat: Chat, repository: MessengerRepository) {
        if (chat.id != id || !callbackData.startsWith("stars:")) return
        val uid = repository.activeAccountFlow.first()?.id ?: return
        if (!messageId.startsWith(starsMessagePrefix(uid)) || !lock.tryLock()) return
        val p = callbackData.split(':')
        val quantity = p.getOrNull(2)?.toIntOrNull()
        try {
            when {
                p[1] == "all" -> choose(repository, uid, p.getOrNull(2), true)
                p[1] == "pack" && quantity != null -> offer(repository, uid, StarsRequest.Buy(quantity, p.getOrNull(3)))
                p[1] == "check" && p.size == 3 -> checkPayment(repository, uid, p[2])
                p[1] == "pay" && p.size in 5..6 && quantity != null -> {
                    val request = StarsRequest.Buy(quantity, p.getOrNull(5))
                    val order = StarsCheckout.create(uid, request, p[3], p[4])
                    invoice(repository, uid, order, false)
                }
                else -> choose(repository, uid)
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            val options = buildList {
                if (p[1] == "pay" && p.size in 5..6 && quantity != null && quantity in quantityRange) {
                    // Retry the original request key after an interrupted response.
                    if (e is java.io.IOException || (e as? VipFailure)?.reason in
                        setOf("IN_PROGRESS", "RATE_LIMITED", "UNAVAILABLE", "PROVIDER_UNAVAILABLE")) {
                        add(row("Повторить запрос", callbackData.removePrefix("stars:")))
                    }
                    val suffix = p.getOrNull(5)?.let { ":$it" }.orEmpty()
                    add(row("Другой способ оплаты", "pack:$quantity$suffix"))
                    add(row("Изменить количество", "all$suffix"))
                } else add(row("Выбрать количество", "choose"))
                add(wallet)
            }
            reply(repository, uid, StarsCheckout.error(e), options)
        } finally { lock.unlock() }
    }

    private suspend fun checkPayment(repo: MessengerRepository, uid: String, order: String) {
        try {
            invoice(repo, uid, StarsCheckout.status(uid, order), true)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            reply(repo, uid, StarsCheckout.error(e), listOf(row("Проверить ещё раз", "check:$order"), wallet))
        }
    }

    private suspend fun invoice(repo: MessengerRepository, uid: String, order: StarsOrder, checking: Boolean) {
        val info = order.invoice
        val target = info.recipient?.let { "Подарок для ID $it" } ?: "Мой кошелёк"
        val title = "$target\n★  ${starLabel(info.quantity)}   ·   ${info.price}\n${vipProviders[info.provider]}"
        val fresh = row("Новая покупка", "choose")
        if (order.paid) {
            reply(repo, uid, "✓ Звёзды зачислены\n\n$title", listOf(wallet, fresh))
            return
        }
        val note = when {
            order.expired -> "Срок ссылки истёк. Если вы уже оплатили счёт, проверьте его ещё раз."
            checking -> "Подтверждения пока нет. Если уже оплатили, не платите повторно."
            else -> "Счёт готов"
        }
        val pay = if (order.expired) emptyList() else listOf(row("К оплате  ·  ${info.price}", "open:${info.id}"))
        reply(repo, uid, "$note\n\n$title", pay + listOf(row("Проверить оплату", "check:${info.id}"), fresh, wallet))
    }

    private suspend fun reply(repo: MessengerRepository, uid: String, text: String, rows: List<List<InlineKeyboardButton>>) {
        if (repo.activeAccountFlow.first()?.id != uid) return
        val markup = BotApiMoshi.moshi.adapter(InlineKeyboardMarkup::class.java).toJson(InlineKeyboardMarkup(rows))
        val body = MessageSanitizer.sanitize(text)
        val message = Message(id = starsMessagePrefix(uid) + UUID.randomUUID(), chatId = id,
            senderId = "bot_$id", text = body, buttonsData = markup)
        repo.insertMessageAndUpdateChat(message, description, name)
    }
}
