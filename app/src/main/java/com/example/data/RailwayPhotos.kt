package com.example.data

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class PhotoFailure(val status: Int) : IOException("Photo API HTTP $status") {
    val notice get() = when (status) {
        401 -> "Для загрузки фото войдите в аккаунт заново."
        403 -> "Нет прав менять фото этого чата."
        413 -> "Слишком большое фото. Выберите файл до 20 МБ или включите сжатие."
        415, 400 -> "Не удалось прочитать изображение. Выберите другое фото."
        429 -> "Слишком много загрузок. Повторите чуть позже."
        else -> "Сервис фотографий временно недоступен. Повторите позже."
    }
}

internal object RailwayPhotos {
    internal const val DEFAULT_ORIGIN = "https://kuotex-production.up.railway.app"
    private val origin by lazy {
        apiBaseUrl("", BuildConfig.KUOTEX_API_BASE_URL.trim().ifEmpty { DEFAULT_ORIGIN })
    }
    private val client by lazy {
        OkHttpClient.Builder().followRedirects(false).retryOnConnectionFailure(false)
            .writeTimeout(90, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS)
            .callTimeout(150, TimeUnit.SECONDS).build()
    }

    private val photoUrl by lazy { Regex(Regex.escape(origin) + "/v1/photos/[0-9a-f]{64}") }
    fun accepts(url: String): Boolean = photoUrl.matches(url)

    private fun checkUser(uid: String) = safeCurrentFirebaseUser()?.takeIf {
        !it.isAnonymous && it.uid == uid
    } ?: throw PhotoFailure(401)

    suspend fun upload(file: File, mime: String, uid: String = safeCurrentFirebaseUser()?.uid.orEmpty(),
                       progress: (Long, Long) -> Unit = { _, _ -> }): String {
        val size = file.length()
        if (size > 20L * 1024 * 1024) throw PhotoFailure(413)
        val body = object : RequestBody() {
            override fun contentType() = mime.substringBefore(';').toMediaType()
            override fun contentLength() = size
            override fun writeTo(sink: BufferedSink) {
                file.source().use { source ->
                    var sent = 0L
                    while (sent < size) {
                        val read = source.read(sink.buffer, minOf(65536L, size - sent))
                        if (read < 0) throw IOException("Incomplete photo")
                        sink.emitCompleteSegments()
                        sent += read
                        progress(sent, size)
                    }
                }
            }
        }
        return publish(uid, "image", null, listOf(body)).single()
    }

    suspend fun uploadJpegs(uid: String, folder: String, chatId: String?, images: List<ByteArray>): List<String> =
        publish(uid, if (chatId == null) folder else "chat", chatId,
            images.map { it.toRequestBody("image/jpeg".toMediaType()) })

    private suspend fun publish(uid: String, kind: String, chatId: String?, parts: List<RequestBody>): List<String> =
        withContext(Dispatchers.IO) {
            val url = "$origin/v1/photos/$kind".toHttpUrl().newBuilder().apply {
                if (chatId != null) addPathSegment(chatId)
            }.build()
            val body = MultipartBody.Builder().setType(MultipartBody.FORM).apply {
                parts.forEachIndexed { i, part -> addFormDataPart("photo", "photo-$i", part) }
            }.build()
            val urls = call(uid, Request.Builder().url(url).post(body)).getJSONArray("urls")
            check(urls.length() == parts.size)
            List(parts.size) { urls.getString(it).also { value -> check(accepts(value)) } }
        }

    suspend fun read(uid: String, path: String): JSONObject =
        call(uid, Request.Builder().url("$origin/v1/photos/$path"))

    suspend fun update(uid: String, path: String, values: Map<String, Any>) {
        val body = JSONObject(values).toString().toRequestBody("application/json".toMediaType())
        call(uid, Request.Builder().url("$origin/v1/photos/$path").put(body))
    }

    private suspend fun call(uid: String, builder: Request.Builder): JSONObject =
        withContext(Dispatchers.IO) {
            for (refresh in listOf(false, true)) {
                val token = checkUser(uid).getIdToken(refresh).await().token ?: throw PhotoFailure(401)
                checkUser(uid)
                val request = builder.header("Authorization", "Bearer $token").build()
                val response = runInterruptible {
                    client.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
                }
                if (response.first == 401 && !refresh) continue
                if (response.first !in 200..201) throw PhotoFailure(response.first)
                checkUser(uid)
                return@withContext JSONObject(response.second)
            }
            throw PhotoFailure(401)
        }
}
