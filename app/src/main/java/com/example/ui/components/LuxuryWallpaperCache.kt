package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * In-memory cache for the shared luxury minimal wallpaper so Compose backdrops never
 * decode the 626 KB JPEG synchronously on the main thread during initial frame transitions.
 */
object LuxuryWallpaperCache {
    @Volatile
    var cachedBitmap: ImageBitmap? = null
        private set

    suspend fun prewarm(context: Context): ImageBitmap? {
        cachedBitmap?.let { return it }
        return withContext(Dispatchers.IO) {
            cachedBitmap ?: decodeDownsampled(context.applicationContext)?.also { decoded ->
                cachedBitmap = decoded
            }
        }
    }

    private fun decodeDownsampled(context: Context): ImageBitmap? {
        return runCatching {
            val res = context.resources
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(res, R.drawable.img_luxury_minimal_wallpaper, bounds)
            var sampleSize = 1
            val targetWidth = 720
            val targetHeight = 1280
            while ((bounds.outWidth / (sampleSize * 2)) >= targetWidth &&
                (bounds.outHeight / (sampleSize * 2)) >= targetHeight
            ) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeResource(res, R.drawable.img_luxury_minimal_wallpaper, opts)?.asImageBitmap()
        }.getOrNull()
    }
}

@Composable
fun rememberLuxuryWallpaperBitmap(): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    val state = produceState<ImageBitmap?>(
        initialValue = LuxuryWallpaperCache.cachedBitmap,
        key1 = context
    ) {
        if (value == null) {
            val decoded = LuxuryWallpaperCache.prewarm(context)
            if (decoded != null) {
                value = decoded
            }
        }
    }
    return state.value
}
