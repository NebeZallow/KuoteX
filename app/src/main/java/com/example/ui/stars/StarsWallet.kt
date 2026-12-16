package com.example.ui.stars

import android.content.Context
import com.example.data.FirestoreClientProvider
import com.example.data.safeCurrentFirebaseUser
import com.example.ui.botapi.vipProviders
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import org.json.JSONArray


internal const val STARS_BOT_ID = "kuotex_stars_bot"
internal val quantityRange = 50..10_000
private val quantityPattern = Regex("[0-9]{1,5}|[1-9][0-9]?[ \u00a0\u202f][0-9]{3}")

internal fun parseStarQuantity(raw: String): Int? {
    val value = raw.trim()
    if (!quantityPattern.matches(value)) return null
    return value.filter { it in '0'..'9' }.toIntOrNull()?.takeIf { it in quantityRange }
}

internal fun formatQuantity(value: Long) = value.toString().reversed().chunked(3)
    .joinToString("\u00A0").reversed()

internal fun starLabel(quantity: Int): String {
    val label = when {
        quantity % 100 in 11..14 -> "звёзд"
        quantity % 10 == 1 -> "звезда"
        quantity % 10 in 2..4 -> "звезды"
        else -> "звёзд"
    }
    return "${formatQuantity(quantity.toLong())} $label"
}

internal fun formatMoney(minor: Long, currency: String): String {
    val cents = minor % 100
    val decimals = if (cents == 0L) "" else "," + cents.toString().padStart(2, '0')
    val symbol = if (currency == "RUB") "₽" else currency
    return "${formatQuantity(minor / 100)}$decimals $symbol"
}

internal data class StarsPackage(val quantity: Int, val rubMinor: Long) {
    val price get() = formatMoney(rubMinor, "RUB")
}

internal class StarsCatalog private constructor(val packages: List<StarsPackage>) {
    private val popular = packages.filter { it.quantity in setOf(100, 250, 500, 1000, 2500, 10000) }
    fun choices(expanded: Boolean) = if (expanded) packages else popular

    fun price(quantity: Int): String {
        require(quantity in quantityRange)
        val index = packages.indexOfFirst { it.quantity >= quantity }
        val high = packages[index]
        if (high.quantity == quantity) return high.price
        val low = packages[index - 1]
        val span = high.quantity - low.quantity
        val delta = (quantity - low.quantity) * (high.rubMinor - low.rubMinor)
        return formatMoney(low.rubMinor + (delta + span - 1) / span, "RUB")
    }

    companion object {
        @Volatile private var instance: StarsCatalog? = null
        fun get(context: Context): StarsCatalog = instance ?: synchronized(this) {
            instance ?: run {
                val rows = JSONArray(context.assets.open("stars.json").bufferedReader().use { it.readText() })
                val packages = (0 until rows.length()).map {
                    val row = rows.getJSONObject(it)
                    StarsPackage(row.getInt("stars"), row.getLong("RUB"))
                }
                check(packages.first().quantity == quantityRange.first && packages.last().quantity == quantityRange.last)
                check(packages.zipWithNext().all { (a, b) -> a.quantity < b.quantity && a.rubMinor < b.rubMinor })
                StarsCatalog(packages).also { instance = it }
            }
        }
    }
}

internal sealed interface StarsRequest {
    data class Buy(val quantity: Int, val recipient: String? = null) : StarsRequest
    data class Check(val order: String) : StarsRequest
    data object Choose : StarsRequest
}

internal data class StarInvoice(
    val id: String, val quantity: Int, val provider: String, val price: String,
    val recipient: String?, val created: Long
)

internal enum class HistoryTab(val label: String) {
    All("Все операции"), Credits("Зачисления"), Debits("Списания")
}

internal data class StarsOperation(
    val id: String, val title: String, val delta: Long, val date: Long,
    val service: String, val payment: String? = null, val otherParty: String? = null
) {
    val signedAmount get() = (if (delta > 0) "+" else "−") + formatQuantity(kotlin.math.abs(delta))
}

internal data class StarsWallet(
    val balance: Long? = null, val cached: Boolean = false, val history: List<StarsOperation> = emptyList(),
    val invoices: List<StarInvoice> = emptyList(), val more: Boolean = false,
    val error: String? = null, val ready: Boolean = false
) {
    fun filtered(tab: HistoryTab) = history.filter {
        tab == HistoryTab.All || (it.delta > 0) == (tab == HistoryTab.Credits)
    }
}

internal fun parseOperation(id: String, fields: Map<String, Any>, uid: String): StarsOperation? {
    val amount = (fields["amount"] as? Number)?.toLong()?.takeIf { it in 1..100_000_000L } ?: return null
    val at = (fields["created_at"] as? Number)?.toLong() ?: return null
    val from = fields["from_user_id"] as? String ?: return null
    val to = fields["to_user_id"] as? String ?: return null
    val meta = fields["metadata"] as? Map<*, *>
    val type = fields["type"]
    if (fields["status"] == "PENDING" && type == "DIRECT_MESSAGE_STAR" &&
        from == uid && to.startsWith("escrow_channel_")) {
        return StarsOperation(id, "Резерв за публикацию", -amount, at, "KuoteX")
    }
    if (fields["status"] != "COMMITTED") return null
    if (type == "BALANCE_TOPUP") {
        // Only this server-reserved namespace contains provider-confirmed payments.
        if (to != uid || id != "stars_" + meta?.get("order_id") || !id.matches(Regex("stars_[a-f0-9]{32}"))) return null
        val gift = meta?.get("gift") == true
        val provider = vipProviders[meta?.get("provider") as? String ?: ""] ?: "KuoteX"
        val money = (meta?.get("paid_minor") as? Number)?.toLong()?.let { formatMoney(it, meta["currency"].toString()) }
        return StarsOperation(id, if (gift) "Подарок вам" else "Пополнение баланса", amount, at,
            if (gift) "Звёзды в подарок" else provider, if (gift) null else money, from.takeIf { gift })
    }
    if (type == "REWARD" && to == uid) return StarsOperation(id, "Вознаграждение", amount, at, "KuoteX")
    // Gift receipts addressed to the recipient describe the gift's value, not an incoming wallet credit.
    if (from != uid) return null
    val title = when (type) {
        "GIFT_PURCHASE" -> "Покупка подарка"
        "GIFT_UPGRADE" -> "Улучшение подарка"
        "DIRECT_MESSAGE_STAR" -> if (to.startsWith("escrow_channel_")) "Предложенная публикация" else return null
        else -> return null
    }
    return StarsOperation(id, title, -amount, at, "KuoteX", otherParty = to.takeIf { it != uid && type == "GIFT_PURCHASE" })
}

private fun DocumentSnapshot.pending(uid: String): StarInvoice? {
    if (!id.matches(Regex("[a-f0-9]{32}"))) return null
    val stars = getLong("stars")?.toInt()?.takeIf { it in quantityRange } ?: return null
    val provider = getString("provider")?.takeIf { it in vipProviders } ?: return null
    val amount = getLong("amount") ?: return null
    return StarInvoice(id, stars, provider, formatMoney(amount, getString("currency") ?: return null),
        getString("recipient")?.takeUnless { it == uid }, getLong("createdAt") ?: return null)
}

internal fun observeWallet(uid: String, pageSize: Long): Flow<StarsWallet> = callbackFlow {
    val db = FirestoreClientProvider.getFirestoreOrNull()
    if (db == null || safeCurrentFirebaseUser()?.let { !it.isAnonymous && it.uid == uid } != true) {
        trySend(StarsWallet(error = "Войдите в аккаунт KuoteX, чтобы открыть кошелёк."))
        close()
        return@callbackFlow
    }
    val owner = db.collection("users").document(uid)
    var state = StarsWallet()
    val pages = mutableMapOf<String, List<StarsOperation>>()
    val more = mutableSetOf<String>()
    val errors = mutableMapOf<String, String>()
    fun publish() {
        if (safeCurrentFirebaseUser()?.uid != uid) return
        trySend(state.copy(error = errors.values.firstOrNull(), more = more.isNotEmpty(),
            ready = pages.size == 2, history = pages.values.flatten().distinctBy { it.id }.sortedByDescending { it.date }))
    }
    val profile = owner.addSnapshotListener(MetadataChanges.INCLUDE) { doc, error ->
        if (doc?.metadata?.hasPendingWrites() == true) return@addSnapshotListener
        val balance = doc?.getLong("balance")
        if (error != null || balance == null) errors["balance"] = "Не удалось получить баланс. Проверьте подключение и профиль."
        else errors.remove("balance")
        state = state.copy(balance = balance, cached = doc?.metadata?.isFromCache == true)
        publish()
    }
    val pending = owner.collection("starInvoices").orderBy("createdAt", Query.Direction.DESCENDING)
        .limit(10).addSnapshotListener { docs, error ->
            if (error != null) errors["pending"] = "Не удалось получить список счетов."
            else errors.remove("pending")
            state = state.copy(invoices = docs?.documents.orEmpty().mapNotNull { it.pending(uid) })
            publish()
        }
    val ledger = listOf("from_user_id", "to_user_id").map { field ->
        db.collection("ledger_transactions").whereEqualTo(field, uid)
            .orderBy("created_at", Query.Direction.DESCENDING).limit(pageSize + 1)
            .addSnapshotListener(MetadataChanges.INCLUDE) { docs, error ->
                if (error != null) errors[field] = "Историю операций не удалось загрузить полностью."
                else errors.remove(field)
                val records = docs?.documents.orEmpty()
                if (records.size > pageSize) more.add(field) else more.remove(field)
                pages[field] = records.take(pageSize.toInt()).filterNot { it.metadata.hasPendingWrites() }
                    .mapNotNull { parseOperation(it.id, it.data.orEmpty(), uid) }
                publish()
            }
    }
    awaitClose { profile.remove(); pending.remove(); ledger.forEach { it.remove() } }
}.conflate()
