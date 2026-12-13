package com.example.miniapp

import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ui.WebAppScreen
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MiniAppWebViewTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun earlySdkCallAndPopupRedirectReturnToOriginalBotDocument() {
        val events = LinkedBlockingQueue<String>()
        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            val origin = "http://127.0.0.1:${server.localPort}"
            thread(isDaemon = true, name = "miniapp-fixture") {
                while (!server.isClosed) {
                    val socket = runCatching { server.accept() }.getOrNull() ?: break
                    socket.use {
                        it.soTimeout = 5000
                        val reader = it.getInputStream().bufferedReader()
                        val path = reader.readLine()?.split(' ')?.getOrNull(1)
                        while (!reader.readLine().isNullOrEmpty()) { /* consume request headers */ }
                        val response = when (path) {
                            "/app" -> html("""
                                <meta name="viewport" content="width=device-width">
                                <button style="position:fixed;inset:0;width:100%;height:100%"
                                    onclick="window.open('/signin')">Sign in</button>
                                <script>
                                  const app = Telegram.WebApp;
                                  app.ready();
                                  app.sendData(app.initData && location.hash === '#/draft' ? 'ready' : 'bad launch');
                                  onmessage = e => {
                                    if (e.origin === location.origin) app.sendData(e.data);
                                  };
                                </script>
                            """)
                            "/signin" -> "302 Found\r\nLocation: /callback\r\nContent-Length: 0\r\n\r\n"
                            "/callback" -> html("""
                                <script>
                                  opener.postMessage(window.KuoteXNative ? 'unexpected bridge' : 'signed in', location.origin);
                                  window.close();
                                </script>
                            """)
                            else -> "204 No Content\r\n\r\n"
                        }
                        it.getOutputStream().write("HTTP/1.0 $response".toByteArray())
                    }
                }
            }
            compose.setContent {
                WebAppScreen(
                    url = "$origin/app#/draft",
                    initData = "",
                    botId = "webview_test_bot",
                    onSendData = { events.offer(it) }
                )
            }
            assertEquals("ready", events.poll(30, TimeUnit.SECONDS))
            compose.waitForIdle()
            onView(isAssignableFrom(WebView::class.java)).perform(click())
            assertEquals("signed in", events.poll(30, TimeUnit.SECONDS))
        }
    }

    private fun html(body: String) =
        "200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.toByteArray().size}\r\n\r\n$body"
}
