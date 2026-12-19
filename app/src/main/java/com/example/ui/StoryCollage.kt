package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.net.Uri
import android.graphics.Paint
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Render two, three or four gallery images into a single portrait story. */
internal suspend fun storyCollage(context: Context, photos: List<Uri>): Uri = withContext(Dispatchers.IO) {
    require(photos.size in 2..4)
    val width = 1080
    val height = 1920
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(output)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        photos.forEachIndexed { index, uri ->
            val request = ImageRequest.Builder(context).data(uri).allowHardware(false).size(width, height / 2).build()
            val source = checkNotNull(context.imageLoader.execute(request).drawable).toBitmap()
            val split = photos.size == 4 || photos.size == 3 && index != 0
            val row = if (photos.size == 4) index / 2 else if (index == 0) 0 else 1
            val col = if (split) (index + photos.size) % 2 else 0
            val w = if (split) width / 2 else width
            val h = height / 2
            val scale = maxOf(w.toFloat() / source.width, h.toFloat() / source.height)
            val dx = (source.width - (w / scale).toInt()) / 2
            val dy = (source.height - (h / scale).toInt()) / 2
            canvas.drawBitmap(source, Rect(dx, dy, source.width - dx, source.height - dy),
                Rect(col * w, row * h, (col + 1) * w, (row + 1) * h), paint)
        }
        val result = File.createTempFile("collage_", ".jpg", context.cacheDir)
        result.outputStream().use { check(output.compress(Bitmap.CompressFormat.JPEG, 93, it)) }
        Uri.fromFile(result)
    } finally {
        output.recycle()
    }
}
