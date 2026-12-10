package com.example.api

import com.example.ui.botapi.CustomBot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

internal object BotUpdateClient {
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
    private val json = "application/json; charset=utf-8".toMediaType()

    suspend fun deliver(bot: CustomBot, update: JSONObject): String? = withContext(Dispatchers.IO) {
        val url = bot.webhookUrl?.toHttpUrlOrNull() ?: return@withContext null
        if (!url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty()) return@withContext null
        val request = Request.Builder().url(url).post(update.toString().toRequestBody(json)).build()
        try {
            client.newCall(request).execute().use { response ->
                response.body?.takeIf { response.isSuccessful && it.contentLength() <= MAX_BYTES }
                    ?.source()?.let { source ->
                        if (source.request(MAX_BYTES + 1)) null else source.readUtf8()
                    }
            }
        } catch (_: IOException) {
            null
        }
    }

    private const val MAX_BYTES = 512L * 1024
}
