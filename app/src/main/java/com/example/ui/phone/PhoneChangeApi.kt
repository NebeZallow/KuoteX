package com.example.ui.phone

import com.example.auth.FirebaseAuthManager
import com.example.di.Injector
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal data class PhoneResult(
    val challenge: String = "",
    val proof: String = "",
    val retrySeconds: Int = 0,
    val changed: Boolean = false
)

internal class PhoneError(val reason: String, val retrySeconds: Int = 0) : Exception(reason)

internal interface PhoneGateway {
    suspend fun refresh(): String
    suspend fun send(number: String, method: PhoneMethod, proof: String): PhoneResult
    suspend fun confirm(number: String, challenge: String, code: String): PhoneResult
}

internal class PhoneChangeApi(private val uid: String) : PhoneGateway {
    private companion object {
        // Keep bearer tokens and OTPs out of the messenger's HTTP logging interceptors.
        val client = OkHttpClient.Builder()
            .callTimeout(50, TimeUnit.SECONDS)
            .readTimeout(48, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }

    override suspend fun refresh(): String {
        val user = FirebaseAuthManager.reloadAccount(uid)
        val phone = user.phoneNumber.orEmpty()
        withContext(Dispatchers.IO) { Injector.get().messengerRepository.syncAuthPhone(uid, phone) }
        return phone
    }

    override suspend fun send(number: String, method: PhoneMethod, proof: String) =
        post(JSONObject().put("action", "send").put("number", number)
            .put("method", method.name.lowercase()).put("proof", proof))

    override suspend fun confirm(number: String, challenge: String, code: String) =
        post(JSONObject().put("action", "confirm").put("number", number)
            .put("challenge", challenge).put("code", code))

    private suspend fun post(body: JSONObject): PhoneResult = withContext(Dispatchers.IO) {
        val user = FirebaseAuthManager.getAuth()?.currentUser?.takeIf { it.uid == uid && !it.isAnonymous }
            ?: throw PhoneError("AUTH_REQUIRED")
        val token = user.getIdToken(false).await().token ?: throw PhoneError("AUTH_REQUIRED")
        val project = FirebaseApp.getInstance().options.projectId ?: throw PhoneError("NOT_CONFIGURED")
        val request = Request.Builder()
            .url("https://europe-west1-" + project + ".cloudfunctions.net/phoneChange")
            .header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) throw PhoneError("NOT_CONFIGURED")
            if (response.body?.contentType()?.subtype != "json") throw PhoneError("UNAVAILABLE")
            val json = JSONObject(response.body!!.string())
            val retry = json.optInt("retrySeconds").coerceIn(0, 3600)
            if (!response.isSuccessful) throw PhoneError(json.optString("error"), retry)
            if (FirebaseAuthManager.getAuth()?.currentUser?.uid != uid) throw PhoneError("AUTH_REQUIRED")
            PhoneResult(json.optString("challenge"), json.optString("proof"), retry, json.optBoolean("changed"))
        }
    }
}
