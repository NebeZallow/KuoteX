package com.example.ui.vip

import com.example.BuildConfig
import com.example.auth.FirebaseAuthManager
import com.example.data.apiBaseUrl
import com.example.mtproto.RailwayMtProto
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject

/** Only the public origin is built into Android. Railway holds the Gemini credential. */
internal object GeminiApi {
    val enabled get() = BuildConfig.KUOTEX_AI_BASE_URL.isNotBlank()
    val destination get() = if (enabled) "Google Gemini через сервер KuoteX" else "Google Gemini"

    private val client by lazy {
        OkHttpClient.Builder().followRedirects(false).callTimeout(42, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS).build()
    }

    suspend fun generate(action: String, payload: JSONObject): String {
        check(enabled)
        val auth = checkNotNull(FirebaseAuthManager.getAuth())
        val user = checkNotNull(auth.currentUser?.takeUnless { it.isAnonymous })
        val token = checkNotNull(user.getIdToken(false).await().token)
        check(auth.currentUser?.uid == user.uid)
        val origin = apiBaseUrl("", BuildConfig.KUOTEX_AI_BASE_URL)
        val json = payload.toString()
        val rpc = RailwayMtProto.call(origin, user.uid, token, "POST", "/ai/$action", json)
        if (rpc != null) {
            check(auth.currentUser?.uid == user.uid)
            check(rpc.first in 200..299)
            return JSONObject(rpc.second).getString("text")
        }
        val request = Request.Builder()
            .url("$origin/ai/$action")
            .header("Authorization", "Bearer $token")
            .post(json.toRequestBody("application/json".toMediaType()))
            .build()
        val result = suspendCancellableCoroutine<String> { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(runCatching {
                        response.use {
                            check(it.isSuccessful)
                            JSONObject(it.body?.string().orEmpty()).getString("text")
                        }
                    })
                }
            })
        }
        check(auth.currentUser?.uid == user.uid)
        return result
    }
}
