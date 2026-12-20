package com.example

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.FirebaseStorageManager
import com.example.data.ProfilePhotos
import com.google.firebase.auth.FirebaseAuth
import java.io.File
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in smoke test for a fresh emulator. The caller provisions and removes a disposable user. */
@RunWith(AndroidJUnit4::class)
class RailwayPhotoDeviceTest {
    @Test fun publishAndRefresh() {
        val registry = InstrumentationRegistry.getInstrumentation()
        val context = registry.targetContext
        val uid = InstrumentationRegistry.getArguments().getString("photoTestUid").orEmpty()
        assumeTrue(uid.matches(Regex("photo_check_[0-9a-f-]{36}")))
        val login = File(context.cacheDir, "photo-test-login")
        assumeTrue(login.isFile)
        val receipt = File(context.cacheDir, "photo-test-urls")
        runBlocking(Dispatchers.IO) {
            val auth = FirebaseAuth.getInstance()
            check(auth.currentUser == null) { "Requires an isolated test device" }
            val source = File(context.cacheDir, "photo-test.jpg")
            try {
                val token = login.readText().trim()
                check(login.delete())
                check(auth.signInWithCustomToken(token).await().user?.uid == uid)
                val bitmap = Bitmap.createBitmap(128, 96, Bitmap.Config.ARGB_8888)
                var previous: String? = null
                for (color in listOf(Color.BLUE, Color.GREEN)) {
                    bitmap.eraseColor(color)
                    source.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
                    val url = ProfilePhotos.publish(context, uid, listOf(Uri.fromFile(source))).single()
                    receipt.appendText(url + "\n")
                    check(url.startsWith("https://") && url != previous)
                    val latest = withTimeout(45_000) {
                        ProfilePhotos.observeAlbum(uid, ProfilePhotos.Album.AVATAR, 1).first()
                    }
                    check(latest.single() == url)
                    previous = url
                }
                bitmap.recycle()
                val result = FirebaseStorageManager.compressAndUploadPhoto(
                    context, "group_photo_test", Uri.fromFile(source)
                )
                check(result.isUploadedToCloud)
                receipt.appendText(result.downloadUrl + "\n")
                assertTrue(result.storagePath.isEmpty())
                val download = URL(result.downloadUrl).openConnection().apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                }
                val bytes = download.getInputStream().use { it.readBytes() }
                assertArrayEquals(result.compressionResult.compressedFile.readBytes(), bytes)
            } finally {
                source.delete()
                login.delete()
                auth.signOut()
            }
        }
    }
}
