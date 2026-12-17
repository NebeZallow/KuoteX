package com.example.ui

import com.example.data.apiBaseUrl
import com.example.ui.media.GifSearchRepository
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class GiphyApiTest {
    @Test
    fun giphyInitializesTrendingAndSearchWithEncodedRussianQuery() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val requests = java.util.concurrent.CopyOnWriteArrayList<String>()
        server.createContext("/v1/gifs/") { request ->
            requests.add(request.requestURI.toString())
            val data = """{"data":[null,{},{"id":"123","images":{"fixed_width":{},"original":{"url":"https://media.giphy.com/123.gif"}}}]}""".toByteArray()
            request.sendResponseHeaders(if (request.requestURI.rawQuery.contains("limited")) 429 else 200, data.size.toLong())
            request.responseBody.use { it.write(data) }
        }
        server.start()
        val endpoint = "http://127.0.0.1:${server.address.port}/v1/gifs/".toHttpUrl()
        suspend fun load(query: String, key: String = "demo") =
            GifSearchRepository.loadPage(query, giphyKey = key, tenorKey = "", endpoint = endpoint)
        try {
            assertEquals("giphy_123", load("").items.single().id)
            val query = "кот & пёс + 🙂"
            assertEquals("https://media.giphy.com/123.gif", load(query).items.single().gifUrl)
            val trending = endpoint.resolve(requests.first())!!
            assertEquals("/v1/gifs/trending", trending.encodedPath)
            assertNull(trending.queryParameter("q"))
            val search = endpoint.resolve(requests.last())!!
            assertEquals("/v1/gifs/search", search.encodedPath)
            assertEquals(query, search.queryParameter("q"))
            assertEquals("demo", search.queryParameter("api_key"))
            assertEquals("ru", search.queryParameter("lang"))
            assertTrue(load("кот", "limited").label.contains("Лимит"))
            assertTrue(load("праздник", "your_api_key").items.isNotEmpty())
            assertEquals(3, requests.size)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun backendSwitchPreservesFirebaseAndRejectsInvalidOrigins() {
        assertEquals("https://europe-west1-demo.cloudfunctions.net", apiBaseUrl("demo", ""))
        assertEquals("https://demo.up.railway.app", apiBaseUrl("demo", "https://demo.up.railway.app/"))
        listOf("http://demo.test", "https://demo.test/other", "https://user:pass@demo.test").forEach {
            assertTrue(runCatching { apiBaseUrl("demo", it) }.isFailure)
        }
    }
}
