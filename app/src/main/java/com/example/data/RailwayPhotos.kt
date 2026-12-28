package com.example.data

import kotlinx.coroutines.ensureActive

import com.example.BuildConfig
import com.example.mtproto.RailwayMtProto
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
        403 -> "Нет прав на публикацию в выбранном профиле или чате."
        413 -> "Лимит фото — 20 МБ, видео и других файлов — 200 МБ."
        415, 400 -> "Проверьте формат файла и параметры публикации."
        429 -> "Слишком много загрузок. Повторите чуть позже."
        else -> "Медиасервис временно недоступен. Повторите позже."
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
            .callTimeout(540, TimeUnit.SECONDS).build()
    }

    private val photoUrl by lazy { Regex(Regex.escape(origin) + "/v1/photos/[0-9a-f]{64}") }
    fun accepts(url: String): Boolean = photoUrl.matches(url)

    private fun checkUser(uid: String) = safeCurrentFirebaseUser()?.takeIf {
        !it.isAnonymous && it.uid == uid
    } ?: throw PhotoFailure(401)

    suspend fun upload(file: File, mime: String, uid: String = safeCurrentFirebaseUser()?.uid.orEmpty(),
                       progress: (Long, Long) -> Unit = { _, _ -> }): String {
        val size = file.length()
        val image = mime.startsWith("image/", true)
        if (size <= 0L) throw PhotoFailure(400)
        if (size > (if (image) 20L else 200L) * 1024 * 1024) throw PhotoFailure(413)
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
        return publish(uid, if (image) "image" else "media", null, listOf(body)).single()
    }

    suspend fun uploadUri(context: android.content.Context, uri: android.net.Uri, uid: String, fallback: String) =
        withContext(Dispatchers.IO) {
            require(uri.scheme == "content" || uri.scheme == "file")
            val resolver = context.contentResolver
            val temp = File.createTempFile("railway-", ".media", context.cacheDir)
            try {
                requireNotNull(resolver.openInputStream(uri)).use { input ->
                    temp.outputStream().use { out ->
                        val buffer = ByteArray(65536)
                        var total = 0L
                        while (true) {
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > 200L * 1024 * 1024) throw PhotoFailure(413)
                            out.write(buffer, 0, count)
                        }
                    }
                }
                upload(temp, resolver.getType(uri) ?: fallback, uid)
            } finally {
                temp.delete()
            }
        }

    suspend fun uploadJpegs(uid: String, folder: String, chatId: String?, images: List<ByteArray>, videos: Map<Int, String> = emptyMap()): List<String> =
        publish(uid, if (chatId == null) folder else "chat", chatId,
            images.map { it.toRequestBody("image/jpeg".toMediaType()) }, videos)

    private suspend fun publish(uid: String, kind: String, chatId: String?, parts: List<RequestBody>, videos: Map<Int, String> = emptyMap()): List<String> =
        withContext(Dispatchers.IO) {
            val url = "$origin/v1/photos/$kind".toHttpUrl().newBuilder().apply {
                if (chatId != null) addPathSegment(chatId)
                videos.forEach { (index, value) -> addQueryParameter("video$index", value.substringAfterLast('/')) }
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
        val json = JSONObject(values).toString()
        val body = json.toRequestBody("application/json".toMediaType())
        call(uid, Request.Builder().url("$origin/v1/photos/$path").put(body), json)
    }

    private suspend fun call(uid: String, builder: Request.Builder, json: String = ""): JSONObject =
        withContext(Dispatchers.IO) {
            for (refresh in listOf(false, true)) {
                val token = checkUser(uid).getIdToken(refresh).await().token ?: throw PhotoFailure(401)
                checkUser(uid)
                val request = builder.header("Authorization", "Bearer $token").build()
                // Multipart uploads keep their streaming body and progress reporting.
                val rpc = if (request.method == "GET" || request.method == "PUT") {
                    val path = request.url.encodedPath + request.url.encodedQuery?.let { "?$it" }.orEmpty()
                    RailwayMtProto.call(origin, uid, token, request.method, path, json)
                } else null
                val response = rpc ?: runInterruptible {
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
