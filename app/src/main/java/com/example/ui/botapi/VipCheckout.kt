package com.example.ui.botapi

import com.example.auth.FirebaseAuthManager
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

internal data class VipPlan(val months: Int, val label: String) {
    val price get() = "${200 * months} ₽"
}

internal val vipPlans = listOf(VipPlan(1, "Месяц"), VipPlan(3, "3 месяца"), VipPlan(6, "6 месяцев"), VipPlan(12, "Год"), VipPlan(24, "Два года"))

internal val vipProviders = linkedMapOf(
    "yookassa" to "ЮKassa", "stripe" to "Stripe",
    "kofi" to "Ko-fi", "crypto" to "Telegram CryptoBot"
)

internal class VipFailure(val reason: String) : Exception(reason)

internal data class VipOrder(
    val id: String, val provider: String, val plan: VipPlan,
    val price: String, val paid: Boolean, val url: String, val expires: Long, val giftTo: String?
)

internal object VipCheckout {
    suspend fun create(uid: String, plan: VipPlan, provider: String, key: String, recipient: String?) =
        post(uid, "checkout", JSONObject().put("months", plan.months).put("provider", provider).put("key", key).put("recipient", recipient))

    suspend fun status(uid: String, id: String) = post(uid, "status", JSONObject().put("id", id))

    private suspend fun post(uid: String, action: String, body: JSONObject): VipOrder {
        val json = PaymentApi.post(uid, action, body)
        val currency = json.getString("currency")
        val price = String.format(Locale.US, "%.2f", json.getLong("amount") / 100.0).removeSuffix(".00")
        return VipOrder(
            json.getString("id"), json.getString("provider"),
            vipPlans.first { it.months == json.getInt("months") },
            price + " " + if (currency == "RUB") "₽" else currency,
            json.getString("status") == "paid",
            json.getString("url").also { require(it.startsWith("https://")) },
            json.optLong("expires"), if (json.isNull("giftTo")) null else json.getString("giftTo")
        )
    }
}

internal object PaymentApi {
    private val client by lazy {
        OkHttpClient.Builder().callTimeout(35, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false).retryOnConnectionFailure(false).build()
    }

    suspend fun post(uid: String, action: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val user = FirebaseAuthManager.getAuth()?.currentUser?.takeIf { it.uid == uid && !it.isAnonymous }
            ?: throw VipFailure("AUTH_REQUIRED")
        val token = user.getIdToken(false).await().token ?: throw VipFailure("AUTH_REQUIRED")
        val project = FirebaseApp.getInstance().options.projectId ?: throw VipFailure("NOT_CONFIGURED")
        val request = Request.Builder()
            .url("https://europe-west1-$project.cloudfunctions.net/vip/$action")
            .header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { response ->
            if (response.body?.contentType()?.subtype != "json") {
                throw VipFailure(if (response.code == 404) "NOT_CONFIGURED" else "UNAVAILABLE")
            }
            val json = JSONObject(response.body!!.string())
            if (!response.isSuccessful) throw VipFailure(json.optString("error"))
            if (FirebaseAuthManager.getAuth()?.currentUser?.uid != uid) throw VipFailure("AUTH_REQUIRED")
            json
        }
    }
}
