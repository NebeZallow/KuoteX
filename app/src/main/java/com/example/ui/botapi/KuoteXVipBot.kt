package com.example.ui.botapi

import com.example.botapi.BotApiMoshi
import com.example.botapi.InlineKeyboardButton
import com.example.botapi.InlineKeyboardMarkup
import com.example.data.MessengerRepository
import com.example.data.ecosystem.KuoteXEcosystemFirestoreManager
import com.example.ui.Chat
import com.example.utils.MessageSanitizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

internal fun vipDate(time: Long) = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(time))

class KuoteXVipBot : Bot {
    override val id = "kuotex_vip_bot"
    override val name = "KuoteX VIP Bot"
    override val description = "Подписка KuoteX VIP от 200 ₽"
    override val category = "Payments & VIP"
    override val longDescription = "Оформление и продление KuoteX VIP. Оплата на странице выбранного сервиса."
    override val commands = listOf(
        BotCommand("start", "Выбрать срок"), BotCommand("buy", "Купить VIP"),
        BotCommand("status", "Моя подписка"), BotCommand("help", "Как оплатить")
    )
    private val processing = Mutex()

    private fun row(label: String, data: String) = listOf(InlineKeyboardButton(label, callbackData = data))

    override suspend fun onMessageReceived(messageText: String, chat: Chat, repository: MessengerRepository) {
        if (chat.id != id) return
        when (messageText.trim().substringBefore(' ').lowercase()) {
            "/status" -> status(repository)
            "/help" -> reply(repository,
                "Выберите срок и способ оплаты. Проверьте сумму и валюту, затем откройте счёт. " +
                    "Подписка включится после подтверждения сервиса. Если статус не изменился, нажмите «Проверить оплату» под счётом.",
                listOf(row("Выбрать срок", "vip:plans")))
            else -> plans(repository)
        }
    }

    private suspend fun plans(repository: MessengerRepository) = reply(repository,
        "✦ KuoteX VIP\n\nДо 10 закреплённых чатов, 4 голоса для буста за каждый месяц, дополнительные настройки приватности и значок VIP.\n\nВыберите срок. Автопродления нет.",
        vipPlans.map { row("${it.label}  ·  ${it.price}", "vip:plan:${it.months}") } +
            listOf(row("Моя подписка", "vip:status")))

    internal suspend fun offer(repository: MessengerRepository, plan: VipPlan, recipient: String? = null) {
        require(recipient == null || recipient.matches(Regex("[A-Za-z0-9_-]{1,128}")))
        val suffix = recipient?.let { ":$it" }.orEmpty()
        val target = recipient?.let { "Подарок для ID $it\n" }.orEmpty()
        val key = UUID.randomUUID().toString().replace("-", "")
        reply(repository,
            "${target}✦ KuoteX VIP  ·  ${plan.label}\nК оплате ${plan.price} за ${plan.months} мес.\n\n" +
                "Выберите способ оплаты. Если сервис принимает другую валюту, покажу итоговую сумму до перехода.",
            vipProviders.map { (code, title) -> row(title, "vip:pay:${plan.months}:$code:$key$suffix") } +
                if (recipient == null) listOf(row("Изменить срок", "vip:plans")) else emptyList())
    }

    private suspend fun status(repository: MessengerRepository) {
        val uid = repository.activeAccountFlow.first()?.id
        val user = KuoteXEcosystemFirestoreManager.currentUserState.value?.takeIf { it.userId == uid }
        val text = when {
            user == null -> "Войдите в аккаунт и дождитесь синхронизации профиля."
            !user.isVipActive() -> "Нет активной подписки."
            user.vipExpiration == 0L -> "Бессрочная подписка."
            else -> "Подписка активна до ${vipDate(user.vipExpiration)}."
        }
        reply(repository, "✦ KuoteX VIP\n$text\nДоступно голосов: ${user?.availableBoostVotes ?: 0}",
            listOf(row("Выбрать срок", "vip:plans")))
    }

    override suspend fun onCallbackQuery(callbackData: String, messageId: String, chat: Chat, repository: MessengerRepository) {
        if (chat.id != id || !processing.tryLock()) return
        try {
            val parts = callbackData.split(':')
            val plan = vipPlans.find { it.months == parts.getOrNull(2)?.toIntOrNull() }
            val uid = repository.activeAccountFlow.first()?.id
            when {
                callbackData == "vip:status" -> status(repository)
                callbackData.startsWith("vip:plan:") && plan != null -> offer(repository, plan)
                callbackData.startsWith("vip:pay:") && plan != null && parts.size in 5..6 && parts[3] in vipProviders ->
                    invoice(repository, VipCheckout.create(uid ?: throw VipFailure("AUTH_REQUIRED"), plan, parts[3], parts[4], parts.getOrNull(5)), false)
                callbackData.startsWith("vip:check:") && parts.size == 3 ->
                    invoice(repository, VipCheckout.status(uid ?: throw VipFailure("AUTH_REQUIRED"), parts[2]), true)
                else -> plans(repository)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = when ((e as? VipFailure)?.reason) {
                "NOT_CONFIGURED" -> "Этот способ оплаты пока не подключён. Выберите другой."
                "AUTH_REQUIRED", "PROFILE_MISSING" -> "Войдите в аккаунт и дождитесь синхронизации профиля."
                "LIFETIME" -> "У вас уже есть бессрочная подписка."
                "EXPIRED" -> "Ссылка устарела. Если вы уже оплатили счёт, проверьте его статус."
                "IN_PROGRESS", "RATE_LIMITED" -> "Подождите несколько секунд и повторите запрос."
                "ORDER_NOT_FOUND" -> "Счёт недоступен для этого аккаунта."
                else -> "Сервис недоступен. Повторите запрос позже. Если уже оплатили, проверьте прежний счёт."
            }
            reply(repository, message, listOf(row("Выбрать срок", "vip:plans")))
        } finally {
            processing.unlock()
        }
    }

    private suspend fun invoice(repository: MessengerRepository, order: VipOrder, checking: Boolean) {
        val target = order.giftTo?.let { "Подарок для ID $it\n" }.orEmpty()
        if (order.paid) {
            val expiry = if (order.expires > 0) "Срок по этому платежу — до ${vipDate(order.expires)}." else "Бессрочный VIP."
            reply(repository, "${target}✓ Оплата подтверждена · ${order.price}\n$expiry", listOf(row("Моя подписка", "vip:status")))
            return
        }
        val instruction = when {
            order.provider == "kofi" -> "\n\nВнесите ровно ${order.price} одним разовым платежом. Скопируйте в поле Message только этот код и отметьте сообщение как приватное:\nKX-${order.id}"
            else -> ""
        }
        val note = if (checking) "\n\nПодтверждения пока нет. Если уже оплатили, не платите повторно." else ""
        reply(repository, "${target}KuoteX VIP  ·  ${order.plan.label}\n${vipProviders[order.provider]}  ·  ${order.price}$instruction$note",
            listOf(listOf(InlineKeyboardButton("Оплатить ${order.price} ↗", url = order.url)),
                row("Проверить оплату", "vip:check:${order.id}"), row("Тарифы для себя", "vip:plans")))
    }

    private suspend fun reply(repository: MessengerRepository, text: String, rows: List<List<InlineKeyboardButton>>) {
        val markup = BotApiMoshi.moshi.adapter(InlineKeyboardMarkup::class.java).toJson(InlineKeyboardMarkup(rows))
        val body = MessageSanitizer.sanitize(text)
        val message = com.example.ui.Message(
            id = UUID.randomUUID().toString(), chatId = id, senderId = "bot_$id", text = body,
            buttonsData = markup, timestamp = System.currentTimeMillis()
        )
        repository.insertMessageAndUpdateChat(message, body, name)
    }
}
