package com.example.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.util.UUID
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object MediaBitmapRenderer {

    /**
     * Inspects actual width, height, size, and duration for any image or video URI.
     */
    suspend fun enrichSourceMetadata(context: Context, item: MediaSourceItem): MediaSourceItem =
        withContext(Dispatchers.IO) {
            var width = item.width
            var height = item.height
            var sizeBytes = item.sizeBytes
            var durationMs = item.durationMs
            var displayName = item.displayName

            runCatching {
                context.contentResolver.query(item.uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst()) {
                        if (nameIdx >= 0 && displayName.isBlank()) {
                            displayName = cursor.getString(nameIdx) ?: displayName
                        }
                        if (sizeIdx >= 0 && sizeBytes <= 0L) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
            }

            if (sizeBytes <= 0L && item.uri.scheme == "file") {
                sizeBytes = runCatching { File(item.uri.path.orEmpty()).length() }.getOrDefault(0L)
            }

            if (item.isVideo && (width <= 0 || height <= 0 || durationMs <= 0L)) {
                val retriever = MediaMetadataRetriever()
                runCatching {
                    retriever.setDataSource(context, item.uri)
                    val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    if (rot == 90 || rot == 270) {
                        width = h
                        height = w
                    } else {
                        width = w
                        height = h
                    }
                    if (dur > 0L) durationMs = dur
                }
                runCatching { retriever.release() }
            } else if (!item.isVideo && (width <= 0 || height <= 0)) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                runCatching {
                    context.contentResolver.openInputStream(item.uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                    val rot = readExifRotation(context, item.uri)
                    if (rot == 90 || rot == 270) {
                        width = opts.outHeight.coerceAtLeast(0)
                        height = opts.outWidth.coerceAtLeast(0)
                    } else {
                        width = opts.outWidth.coerceAtLeast(0)
                        height = opts.outHeight.coerceAtLeast(0)
                    }
                }
            }

            item.copy(
                displayName = displayName.ifBlank { if (item.isVideo) "video.mp4" else "photo.jpg" },
                width = width,
                height = height,
                sizeBytes = sizeBytes,
                durationMs = durationMs
            )
        }

    suspend fun extractVideoFilmstripThumbnails(
        context: Context,
        uri: Uri,
        frameCount: Int = 10
    ): List<Bitmap> = withContext(Dispatchers.IO) {
        val frames = mutableListOf<Bitmap>()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(1000L) ?: 10_000L
            for (i in 0 until frameCount) {
                val timeUs = ((durationMs * (i + 0.5f) / frameCount).toLong()) * 1000L
                val bmp = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (bmp != null) {
                    val thumbH = 96
                    val thumbW = ((bmp.width.toFloat() / bmp.height.coerceAtLeast(1)) * thumbH)
                        .roundToInt().coerceIn(54, 140)
                    val scaled = Bitmap.createScaledBitmap(bmp, thumbW, thumbH, true)
                    if (scaled != bmp) bmp.recycle()
                    frames += scaled
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }
        frames
    }

    /**
     * Loads a display-sized bitmap (up to maxDim px) for fast preview & pixel sampling.
     */
    suspend fun loadDisplayBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int = 1440
    ): Bitmap? = withContext(Dispatchers.IO) {
        val scheme = uri.scheme?.lowercase()
        if (scheme == "http" || scheme == "https") {
            return@withContext runCatching {
                URL(uri.toString()).openStream().use { stream ->
                    val raw = BitmapFactory.decodeStream(stream) ?: return@runCatching null
                    downscaleIfNeeded(raw, maxDimension)
                }
            }.getOrNull()
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
        }
        val rawW = bounds.outWidth.coerceAtLeast(1)
        val rawH = bounds.outHeight.coerceAtLeast(1)
        val sampleSize = computeInSampleSize(rawW, rawH, maxDimension)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }.getOrNull() ?: return@withContext null

        val exifRot = readExifRotation(context, uri)
        val rotated = if (exifRot != 0) {
            val m = Matrix().apply { postRotate(exifRot.toFloat()) }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true).also {
                if (it != decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        downscaleIfNeeded(rotated, maxDimension)
    }

    /**
     * Renders the full non-destructive edit pipeline (crop/flip/rotate, color matrix, RGB curves,
     * gradient blur, vignette, vector strokes/glow/arrows/eraser, shapes, stickers, text) into a
     * JPEG file in cacheDir ready for upload/sending.
     */
    suspend fun renderEditedBitmapToFile(
        context: Context,
        sourceUri: Uri,
        snapshot: MediaEditSnapshot,
        maxDimension: Int = 1920,
        jpegQuality: Int = 92
    ): Uri? = withContext(Dispatchers.IO) {
        val base = loadDisplayBitmap(context, sourceUri, maxDimension) ?: return@withContext null
        try {
            val adjusted = renderViewport(base, snapshot.crop, snapshot.tune, snapshot.blur)
            if (adjusted !== base) base.recycle()
            val frame = if (adjusted.isMutable) adjusted else {
                adjusted.copy(Bitmap.Config.ARGB_8888, true).also { adjusted.recycle() }
            }
            // Overlays and blur guides use normalized coordinates on the untrimmed frame.
            drawMarkupLayers(Canvas(frame), frame.width.toFloat(), frame.height.toFloat(), snapshot)
            val finalBitmap = cropFrame(frame, snapshot.crop)
            if (finalBitmap !== frame) frame.recycle()

            val outDir = File(context.filesDir, "edited_media").apply { mkdirs() }
            val outFile = File(outDir, "edited_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
            try {
                FileOutputStream(outFile).use { fos ->
                    check(finalBitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(70, 100), fos))
                }
                Uri.fromFile(outFile)
            } catch (failure: Exception) {
                outFile.delete()
                throw failure
            } finally {
                finalBitmap.recycle()
            }
        } catch (failure: Exception) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (!base.isRecycled) base.recycle()
            null
        }
    }

    /**
     * Creates a heavily blurred version of a display bitmap for fast interactive gradient blur preview.
     */
    fun createFastBlurredCopy(source: Bitmap, radius: Int = 18): Bitmap {
        val downW = (source.width / 4).coerceAtLeast(32)
        val downH = (source.height / 4).coerceAtLeast(32)
        val small = Bitmap.createScaledBitmap(source, downW, downH, true)
        val blurredSmall = stackBlur(small, radius.coerceIn(4, 28))
        if (blurredSmall !== small && small !== source) small.recycle()
        val result = Bitmap.createScaledBitmap(blurredSmall, source.width, source.height, true)
        if (result != blurredSmall) blurredSmall.recycle()
        return result
    }

    fun applyGradientBlur(source: Bitmap, blurState: BlurRegionState): Bitmap {
        if (!blurState.isActive) return source
        val radius = (8 + blurState.intensity * 18f).roundToInt().coerceIn(6, 26)
        val blurredFull = createFastBlurredCopy(source, radius)

        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val w = source.width.toFloat()
        val h = source.height.toFloat()

        // Draw sharp base first
        canvas.drawBitmap(source, 0f, 0f, null)

        // Create masked blur layer in offscreen buffer
        val maskedBlur = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(maskedBlur)
        maskCanvas.drawBitmap(blurredFull, 0f, 0f, null)

        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }

        val cx = blurState.centerX.coerceIn(0f, 1f) * w
        val cy = blurState.centerY.coerceIn(0f, 1f) * h
        val minDim = min(w, h)

        if (blurState.mode == GradientBlurMode.RADIAL) {
            val innerR = (blurState.innerRadius * minDim).coerceAtLeast(8f)
            val outerR = (blurState.outerRadius * minDim).coerceAtLeast(innerR + 24f)
            val innerStop = (innerR / outerR).coerceIn(0.05f, 0.92f)
            val maxAlpha = (blurState.intensity.coerceIn(0.1f, 1f) * 255).roundToInt()
            val fullBlurColor = android.graphics.Color.argb(maxAlpha, 255, 255, 255)
            maskPaint.shader = RadialGradient(
                cx, cy, outerR,
                intArrayOf(0x00FFFFFF, fullBlurColor, fullBlurColor),
                floatArrayOf(innerStop, 1f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            val halfBand = (blurState.innerRadius * minDim * 0.85f).coerceAtLeast(16f)
            val falloff = (blurState.outerRadius * minDim * 1.15f).coerceAtLeast(halfBand + 32f)
            val maxAlpha = (blurState.intensity.coerceIn(0.1f, 1f) * 255).roundToInt()
            val edgeAlpha = android.graphics.Color.argb(maxAlpha, 255, 255, 255)
            val rad = Math.toRadians(blurState.angleDegrees.toDouble())
            val dx = sin(rad).toFloat() * falloff
            val dy = cos(rad).toFloat() * falloff
            val bandRatio = (halfBand / falloff).coerceIn(0.05f, 0.85f)
            maskPaint.shader = LinearGradient(
                cx - dx, cy - dy, cx + dx, cy + dy,
                intArrayOf(edgeAlpha, 0x00FFFFFF, 0x00FFFFFF, edgeAlpha),
                floatArrayOf(0f, 0.5f - bandRatio * 0.5f, 0.5f + bandRatio * 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        maskCanvas.drawRect(0f, 0f, w, h, maskPaint)
        canvas.drawBitmap(maskedBlur, 0f, 0f, null)

        blurredFull.recycle()
        maskedBlur.recycle()
        return out
    }

    internal fun renderViewport(
        src: Bitmap, crop: MediaCropState, tune: MediaTuneState, blur: BlurRegionState
    ): Bitmap {
        var current = src
        val turns = ((crop.quarterTurns % 4) + 4) % 4
        if (turns != 0 || crop.flipHorizontal) {
            val m = Matrix()
            if (crop.flipHorizontal) m.postScale(-1f, 1f)
            if (turns != 0) m.postRotate(turns * 90f)
            current = Bitmap.createBitmap(current, 0, 0, current.width, current.height, m, true)
        }

        if (kotlin.math.abs(crop.straightenerDegrees) > 0.05f) {
            val w = current.width.toFloat()
            val h = current.height.toFloat()
            val rad = kotlin.math.abs(Math.toRadians(crop.straightenerDegrees.toDouble()))
            // Auto-zoom scale so straightener rotation never leaves black corners inside the frame
            val zoomScale = (cos(rad) + max(w / h, h / w) * sin(rad)).toFloat()
            val rotated = Bitmap.createBitmap(current.width, current.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(rotated)
            c.translate(w / 2f, h / 2f)
            c.rotate(crop.straightenerDegrees)
            c.scale(zoomScale, zoomScale)
            c.drawBitmap(current, -w / 2f, -h / 2f, Paint(Paint.FILTER_BITMAP_FLAG))
            if (current != src) current.recycle()
            current = rotated
        }

        val adjusted = renderAdjustments(current, tune, blur)
        if (adjusted !== current && current !== src) current.recycle()
        return adjusted
    }

    private fun cropFrame(frame: Bitmap, crop: MediaCropState): Bitmap {
        val x = (crop.left * frame.width).roundToInt().coerceIn(0, frame.width - 1)
        val y = (crop.top * frame.height).roundToInt().coerceIn(0, frame.height - 1)
        val right = (crop.right * frame.width).roundToInt().coerceIn(x + 1, frame.width)
        val bottom = (crop.bottom * frame.height).roundToInt().coerceIn(y + 1, frame.height)
        if (x == 0 && y == 0 && right == frame.width && bottom == frame.height) return frame
        return Bitmap.createBitmap(frame, x, y, right - x, bottom - y)
    }

    // The caller owns src. Do not recycle it: preview may still be drawing the original.
    internal fun renderAdjustments(src: Bitmap, tune: MediaTuneState, blur: BlurRegionState): Bitmap {
        val toned = applyTuneAndCurves(src, tune)
        val adjusted = if (blur.isActive) applyGradientBlur(toned, blur) else toned
        if (toned !== src && toned !== adjusted) toned.recycle()
        if (tune.vignette > 0f) {
            drawVignette(Canvas(adjusted), adjusted.width.toFloat(), adjusted.height.toFloat(), tune.vignette / 100f)
        }
        return adjusted
    }

    private fun applyTuneAndCurves(src: Bitmap, tune: MediaTuneState): Bitmap {
        if (!tune.isModified) return src

        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = ColorMatrix(MediaEditorMath.buildTuneColorMatrixValues(tune))
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(src, 0f, 0f, paint)

        val needsPixelPass = tune.curves.isModified ||
            kotlin.math.abs(tune.highlights) > 0f ||
            kotlin.math.abs(tune.shadows) > 0f ||
            tune.shadowsTintColor != 0 ||
            tune.highlightsTintColor != 0 ||
            tune.grain > 0f ||
            tune.sharpen > 0f

        if (needsPixelPass) {
            val table = if (tune.curves.isModified) EditorCurves.table(tune.curves) else null

            val w = out.width
            val h = out.height
            val pixels = IntArray(w * h)
            out.getPixels(pixels, 0, w, 0, 0, w, h)

            val hiAdj = (tune.highlights / 100f) * 58f
            val shAdj = (tune.shadows / 100f) * 58f
            val grainAmp = (tune.grain / 100f) * 36f
            val shTintR = if (tune.shadowsTintColor != 0) android.graphics.Color.red(tune.shadowsTintColor) - 128 else 0
            val shTintG = if (tune.shadowsTintColor != 0) android.graphics.Color.green(tune.shadowsTintColor) - 128 else 0
            val shTintB = if (tune.shadowsTintColor != 0) android.graphics.Color.blue(tune.shadowsTintColor) - 128 else 0
            val hiTintR = if (tune.highlightsTintColor != 0) android.graphics.Color.red(tune.highlightsTintColor) - 128 else 0
            val hiTintG = if (tune.highlightsTintColor != 0) android.graphics.Color.green(tune.highlightsTintColor) - 128 else 0
            val hiTintB = if (tune.highlightsTintColor != 0) android.graphics.Color.blue(tune.highlightsTintColor) - 128 else 0

            var seed = 0x517CC1B7
            for (i in pixels.indices) {
                val p = pixels[i]
                val a = p ushr 24
                var r = (p ushr 16) and 0xFF
                var g = (p ushr 8) and 0xFF
                var b = p and 0xFF

                if (table != null) {
                    r = (table[r] ushr 16) and 255
                    g = (table[g] ushr 8) and 255
                    b = table[b] and 255
                }

                val lumNorm = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                if (kotlin.math.abs(hiAdj) > 0f || kotlin.math.abs(shAdj) > 0f) {
                    val hiWeight = lumNorm * lumNorm
                    val shWeight = (1f - lumNorm) * (1f - lumNorm)
                    val delta = (hiAdj * hiWeight + shAdj * shWeight).roundToInt()
                    r += delta
                    g += delta
                    b += delta
                }

                if (tune.shadowsTintColor != 0) {
                    val wShadow = (1f - lumNorm).coerceIn(0f, 1f) * 0.28f
                    r += (shTintR * wShadow).roundToInt()
                    g += (shTintG * wShadow).roundToInt()
                    b += (shTintB * wShadow).roundToInt()
                }
                if (tune.highlightsTintColor != 0) {
                    val wHigh = lumNorm.coerceIn(0f, 1f) * 0.28f
                    r += (hiTintR * wHigh).roundToInt()
                    g += (hiTintG * wHigh).roundToInt()
                    b += (hiTintB * wHigh).roundToInt()
                }

                if (grainAmp > 0f) {
                    seed = seed xor (seed shl 13)
                    seed = seed xor (seed ushr 17)
                    seed = seed xor (seed shl 5)
                    val noise = (((seed and 0xFF) / 255f) - 0.5f) * grainAmp
                    val nInt = noise.roundToInt()
                    r += nInt
                    g += nInt
                    b += nInt
                }

                pixels[i] = (a shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
            }

            if (tune.sharpen > 0f && w >= 3 && h >= 3) {
                val sharpStrength = (tune.sharpen / 100f) * 0.9f
                val copyPx = pixels.copyOf()
                for (y in 1 until h - 1) {
                    val rowOffset = y * w
                    for (x in 1 until w - 1) {
                        val idx = rowOffset + x
                        val center = copyPx[idx]
                        val up = copyPx[idx - w]
                        val down = copyPx[idx + w]
                        val left = copyPx[idx - 1]
                        val right = copyPx[idx + 1]

                        val ca = center ushr 24
                        val cr = (center ushr 16) and 0xFF
                        val cg = (center ushr 8) and 0xFF
                        val cb = center and 0xFF

                        val avgR = (((up ushr 16) and 0xFF) + ((down ushr 16) and 0xFF) + ((left ushr 16) and 0xFF) + ((right ushr 16) and 0xFF)) / 4f
                        val avgG = (((up ushr 8) and 0xFF) + ((down ushr 8) and 0xFF) + ((left ushr 8) and 0xFF) + ((right ushr 8) and 0xFF)) / 4f
                        val avgB = ((up and 0xFF) + (down and 0xFF) + (left and 0xFF) + (right and 0xFF)) / 4f

                        val nr = (cr + (cr - avgR) * sharpStrength).roundToInt().coerceIn(0, 255)
                        val ng = (cg + (cg - avgG) * sharpStrength).roundToInt().coerceIn(0, 255)
                        val nb = (cb + (cb - avgB) * sharpStrength).roundToInt().coerceIn(0, 255)
                        pixels[idx] = (ca shl 24) or (nr shl 16) or (ng shl 8) or nb
                    }
                }
            }

            out.setPixels(pixels, 0, w, 0, 0, w, h)
        }

        return out
    }

    /**
     * Generates a Telegram-style foreground subject cutout with crisp white sticker contour.
     */
    fun extractSubjectCutoutBitmap(source: Bitmap): Bitmap {
        val maxDim = 512
        val work = downscaleIfNeeded(source, maxDim).copy(Bitmap.Config.ARGB_8888, true)
        val w = work.width
        val h = work.height
        val pixels = IntArray(w * h)
        work.getPixels(pixels, 0, w, 0, 0, w, h)

        // Sample border background color median/average
        var bgR = 0L
        var bgG = 0L
        var bgB = 0L
        var borderCount = 0
        for (x in 0 until w) {
            listOf(pixels[x], pixels[(h - 1) * w + x]).forEach { p ->
                bgR += (p ushr 16) and 0xFF
                bgG += (p ushr 8) and 0xFF
                bgB += p and 0xFF
                borderCount++
            }
        }
        for (y in 0 until h) {
            listOf(pixels[y * w], pixels[y * w + (w - 1)]).forEach { p ->
                bgR += (p ushr 16) and 0xFF
                bgG += (p ushr 8) and 0xFF
                bgB += p and 0xFF
                borderCount++
            }
        }
        val avgBgR = (bgR / borderCount.coerceAtLeast(1)).toInt()
        val avgBgG = (bgG / borderCount.coerceAtLeast(1)).toInt()
        val avgBgB = (bgB / borderCount.coerceAtLeast(1)).toInt()

        val mask = FloatArray(w * h)
        val cx = w / 2f
        val cy = h / 2f
        val maxRadius = kotlin.math.hypot(cx.toDouble(), cy.toDouble()).toFloat().coerceAtLeast(1f)

        var foregroundCount = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                val p = pixels[idx]
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                val colorDist = kotlin.math.sqrt(
                    ((r - avgBgR) * (r - avgBgR) + (g - avgBgG) * (g - avgBgG) + (b - avgBgB) * (b - avgBgB)).toDouble()
                ).toFloat()
                val radialNorm = kotlin.math.hypot((x - cx).toDouble(), (y - cy).toDouble()).toFloat() / maxRadius
                // Foreground score combines background color contrast + center spatial focus
                val score = (colorDist / 64f) + (1f - radialNorm).coerceIn(0f, 1f) * 0.65f
                val alphaFactor = ((score - 0.72f) / 0.32f).coerceIn(0f, 1f)
                mask[idx] = alphaFactor
                if (alphaFactor > 0.5f) foregroundCount++
            }
        }

        // Fallback elliptical foreground oval if image is very low contrast
        val useFallbackOval = foregroundCount < (w * h * 0.06f) || foregroundCount > (w * h * 0.94f)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                val p = pixels[idx]
                val aFactor = if (useFallbackOval) {
                    val nx = (x - cx) / (w * 0.36f).coerceAtLeast(1f)
                    val ny = (y - cy) / (h * 0.42f).coerceAtLeast(1f)
                    val d = kotlin.math.sqrt((nx * nx + ny * ny).toDouble()).toFloat()
                    ((1.08f - d) / 0.14f).coerceIn(0f, 1f)
                } else {
                    mask[idx]
                }
                val origA = (p ushr 24) and 0xFF
                val newA = (origA * aFactor).roundToInt().coerceIn(0, 255)
                pixels[idx] = (newA shl 24) or (p and 0x00FFFFFF)
            }
        }

        // Draw crisp 6px white Telegram sticker border around foreground cutout
        val borderPx = pixels.copyOf()
        val outlineR = 5
        for (y in outlineR until h - outlineR) {
            for (x in outlineR until w - outlineR) {
                val idx = y * w + x
                val a = (pixels[idx] ushr 24) and 0xFF
                if (a < 200) {
                    var nearFg = false
                    var dy = -outlineR
                    while (dy <= outlineR && !nearFg) {
                        var dx = -outlineR
                        while (dx <= outlineR) {
                            if (dx * dx + dy * dy <= outlineR * outlineR) {
                                val na = (pixels[(y + dy) * w + (x + dx)] ushr 24) and 0xFF
                                if (na >= 180) {
                                    nearFg = true
                                    break
                                }
                            }
                            dx++
                        }
                        dy++
                    }
                    if (nearFg && a < 48) {
                        borderPx[idx] = android.graphics.Color.WHITE
                    }
                }
            }
        }

        work.setPixels(borderPx, 0, w, 0, 0, w, h)
        return work
    }

    suspend fun createSubjectCutoutStickerFile(
        context: Context,
        sourceUri: Uri
    ): File? = withContext(Dispatchers.IO) {
        val base = loadDisplayBitmap(context, sourceUri, 768) ?: return@withContext null
        try {
            val cutout = extractSubjectCutoutBitmap(base)
            if (cutout != base) base.recycle()
            val dir = File(context.filesDir, "custom_stickers").apply { mkdirs() }
            val outFile = File(dir, "sticker_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.png")
            FileOutputStream(outFile).use { fos ->
                cutout.compress(Bitmap.CompressFormat.PNG, 100, fos)
                fos.flush()
            }
            cutout.recycle()
            outFile
        } catch (_: Throwable) {
            if (!base.isRecycled) base.recycle()
            null
        }
    }

    private fun drawVignette(canvas: Canvas, w: Float, h: Float, strength: Float) {
        val radius = max(w, h) * 0.72f
        val alpha = (strength.coerceIn(0f, 1f) * 210).roundToInt()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w / 2f, h / 2f, radius,
                intArrayOf(0x00000000, android.graphics.Color.argb(alpha / 2, 0, 0, 0), android.graphics.Color.argb(alpha, 0, 0, 0)),
                floatArrayOf(0.45f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    internal fun drawMarkupLayers(
        canvas: Canvas,
        width: Float,
        height: Float,
        snapshot: MediaEditSnapshot
    ) {
        val minDim = min(width, height)

        // Draw strokes + shapes on an offscreen layer so ERASER uses PorterDuff.Mode.CLEAR safely
        if (snapshot.strokes.isNotEmpty() || snapshot.shapes.isNotEmpty()) {
            val layer = Bitmap.createBitmap(width.roundToInt().coerceAtLeast(1), height.roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val lc = Canvas(layer)

            snapshot.strokes.forEach { stroke ->
                if (stroke.normalizedPoints.isEmpty()) return@forEach
                val pxWidth = (stroke.strokeWidthNorm * minDim).coerceAtLeast(3f)
                val path = Path().apply {
                    val first = stroke.normalizedPoints.first()
                    moveTo(first.x * width, first.y * height)
                    for (i in 1 until stroke.normalizedPoints.size) {
                        val pt = stroke.normalizedPoints[i]
                        lineTo(pt.x * width, pt.y * height)
                    }
                }

                when (stroke.toolType) {
                    BrushToolType.ERASER -> {
                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeWidth = pxWidth * 1.4f
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                        }
                        lc.drawPath(path, p)
                    }
                    BrushToolType.NEON -> {
                        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeWidth = pxWidth * 2.1f
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                            color = stroke.colorArgb
                            maskFilter = BlurMaskFilter(pxWidth * 0.9f, BlurMaskFilter.Blur.NORMAL)
                        }
                        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeWidth = pxWidth * 0.65f
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                            color = android.graphics.Color.WHITE
                        }
                        lc.drawPath(path, glowPaint)
                        lc.drawPath(path, corePaint)
                    }
                    BrushToolType.MARKER -> {
                        val baseColor = stroke.colorArgb
                        val markerAlpha = (android.graphics.Color.alpha(baseColor) * 0.45f).roundToInt().coerceIn(30, 140)
                        val markerColor = android.graphics.Color.argb(
                            markerAlpha,
                            android.graphics.Color.red(baseColor),
                            android.graphics.Color.green(baseColor),
                            android.graphics.Color.blue(baseColor)
                        )
                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeWidth = pxWidth * 1.85f
                            strokeCap = Paint.Cap.SQUARE
                            strokeJoin = Paint.Join.ROUND
                            color = markerColor
                        }
                        lc.drawPath(path, p)
                    }
                    BrushToolType.ARROW -> {
                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeWidth = pxWidth
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                            color = stroke.colorArgb
                        }
                        lc.drawPath(path, p)
                        if (stroke.normalizedPoints.size >= 2) {
                            val tail = stroke.normalizedPoints[max(0, stroke.normalizedPoints.size - 4)]
                            val tip = stroke.normalizedPoints.last()
                            drawArrowHead(
                                lc,
                                tail.x * width,
                                tail.y * height,
                                tip.x * width,
                                tip.y * height,
                                pxWidth * 3.1f,
                                p
                            )
                        }
                    }
                    BrushToolType.PEN, BrushToolType.BLUR_TOOL -> {
                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeWidth = pxWidth
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                            color = stroke.colorArgb
                        }
                        lc.drawPath(path, p)
                    }
                }
            }

            snapshot.shapes.forEach { shape ->
                drawShapeOnAndroidCanvas(lc, shape, width, height, minDim)
            }

            canvas.drawBitmap(layer, 0f, 0f, null)
            layer.recycle()
        }

        // Stickers
        snapshot.stickers.forEach { sticker ->
            canvas.save()
            val sx = sticker.centerNorm.x * width
            val sy = sticker.centerNorm.y * height
            canvas.translate(sx, sy)
            canvas.rotate(sticker.rotationDegrees)
            canvas.scale(sticker.scale, sticker.scale)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = minDim * 0.14f
                textAlign = Paint.Align.CENTER
            }
            val fm = textPaint.fontMetrics
            val baselineY = -(fm.ascent + fm.descent) / 2f
            canvas.drawText(sticker.content, 0f, baselineY, textPaint)
            canvas.restore()
        }

        // Texts
        snapshot.texts.forEach { txt ->
            if (txt.text.isBlank()) return@forEach
            canvas.save()
            val tx = txt.centerNorm.x * width
            val ty = txt.centerNorm.y * height
            canvas.translate(tx, ty)
            canvas.rotate(txt.rotationDegrees)
            canvas.scale(txt.scale, txt.scale)

            val textSizePx = minDim * 0.068f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = textSizePx
                color = txt.colorArgb
                typeface = typefaceForName(txt.fontName)
                textAlign = when (txt.alignment) {
                    EditorTextAlignment.LEFT -> Paint.Align.LEFT
                    EditorTextAlignment.CENTER -> Paint.Align.CENTER
                    EditorTextAlignment.RIGHT -> Paint.Align.RIGHT
                }
            }
            val lines = txt.text.split("\n")
            val lineHeight = textSizePx * 1.22f
            val totalH = lines.size * lineHeight
            val maxLineW = lines.maxOfOrNull { paint.measureText(it) } ?: 40f
            val padX = textSizePx * 0.45f
            val padY = textSizePx * 0.25f

            val rectLeft = when (txt.alignment) {
                EditorTextAlignment.LEFT -> -padX
                EditorTextAlignment.CENTER -> -maxLineW / 2f - padX
                EditorTextAlignment.RIGHT -> -maxLineW - padX
            }
            val rect = RectF(
                rectLeft,
                -totalH / 2f - padY,
                rectLeft + maxLineW + padX * 2f,
                totalH / 2f + padY
            )

            when (txt.bgStyle) {
                EditorTextBgStyle.FILLED_DARK -> {
                    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.argb(185, 18, 18, 22)
                    }
                    canvas.drawRoundRect(rect, 18f, 18f, bgPaint)
                }
                EditorTextBgStyle.FILLED_COLOR -> {
                    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = txt.colorArgb }
                    canvas.drawRoundRect(rect, 18f, 18f, bgPaint)
                    val lum = (android.graphics.Color.red(txt.colorArgb) * 0.299 +
                        android.graphics.Color.green(txt.colorArgb) * 0.587 +
                        android.graphics.Color.blue(txt.colorArgb) * 0.114)
                    paint.color = if (lum > 155) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                }
                EditorTextBgStyle.OUTLINE -> {
                    val strokePaint = Paint(paint).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = textSizePx * 0.14f
                        strokeJoin = Paint.Join.ROUND
                        color = android.graphics.Color.BLACK
                    }
                    lines.forEachIndexed { idx, line ->
                        val y = -totalH / 2f + lineHeight * (idx + 0.78f)
                        canvas.drawText(line, 0f, y, strokePaint)
                    }
                }
                EditorTextBgStyle.TRANSPARENT -> {
                    paint.setShadowLayer(6f, 0f, 3f, android.graphics.Color.argb(180, 0, 0, 0))
                }
            }

            lines.forEachIndexed { idx, line ->
                val y = -totalH / 2f + lineHeight * (idx + 0.78f)
                canvas.drawText(line, 0f, y, paint)
            }
            canvas.restore()
        }
    }

    private fun drawArrowHead(
        canvas: Canvas,
        fromX: Float,
        fromY: Float,
        tipX: Float,
        tipY: Float,
        headLen: Float,
        paint: Paint
    ) {
        val angle = atan2((tipY - fromY).toDouble(), (tipX - fromX).toDouble())
        val spread = Math.toRadians(28.0)
        val x1 = tipX - (headLen * cos(angle - spread)).toFloat()
        val y1 = tipY - (headLen * sin(angle - spread)).toFloat()
        val x2 = tipX - (headLen * cos(angle + spread)).toFloat()
        val y2 = tipY - (headLen * sin(angle + spread)).toFloat()
        canvas.drawLine(tipX, tipY, x1, y1, paint)
        canvas.drawLine(tipX, tipY, x2, y2, paint)
    }

    private fun drawShapeOnAndroidCanvas(
        canvas: Canvas,
        shape: EditorShapeItem,
        width: Float,
        height: Float,
        minDim: Float
    ) {
        val cx = shape.centerNorm.x * width
        val cy = shape.centerNorm.y * height
        val w = (shape.widthNorm * width).coerceAtLeast(24f)
        val h = (shape.heightNorm * height).coerceAtLeast(24f)
        val strokePx = (shape.strokeWidthNorm * minDim).coerceAtLeast(4f)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = shape.colorArgb
            style = if (shape.filled) Paint.Style.FILL else Paint.Style.STROKE
            strokeWidth = strokePx
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(shape.rotationDegrees)

        val hw = w / 2f
        val hh = h / 2f
        when (shape.type) {
            EditorShapeType.CIRCLE -> canvas.drawOval(RectF(-hw, -hh, hw, hh), paint)
            EditorShapeType.RECTANGLE -> canvas.drawRoundRect(RectF(-hw, -hh, hw, hh), min(hw, hh) * 0.16f, min(hw, hh) * 0.16f, paint)
            EditorShapeType.STAR -> {
                val path = Path()
                val outer = min(hw, hh)
                val inner = outer * 0.44f
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) outer else inner
                    val a = -PI / 2.0 + i * PI / 5.0
                    val px = (cos(a) * r).toFloat()
                    val py = (sin(a) * r).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                canvas.drawPath(path, paint)
            }
            EditorShapeType.CLOUD -> {
                val path = Path().apply {
                    addOval(RectF(-hw, -hh * 0.85f, hw, hh * 0.65f), Path.Direction.CW)
                    moveTo(-hw * 0.35f, hh * 0.58f)
                    lineTo(-hw * 0.68f, hh)
                    lineTo(-hw * 0.05f, hh * 0.64f)
                }
                canvas.drawPath(path, paint)
            }
            EditorShapeType.ARROW -> {
                canvas.drawLine(-hw, 0f, hw, 0f, paint)
                drawArrowHead(canvas, -hw, 0f, hw, 0f, min(w, h) * 0.36f, paint)
            }
        }
        canvas.restore()
    }

    private fun typefaceForName(name: String): Typeface {
        return when (name) {
            "Italic" -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
            "Serif", "Merriweather" -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
            "Mono-serif", "Cutive Mono" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            "Dancing Script", "Coming Soon" -> Typeface.create("cursive", Typeface.BOLD)
            "Condensed", "Carrois Gothic" -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
            else -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }

    fun samplePixelColor(bitmap: Bitmap?, normOffset: Offset): Color? {
        if (bitmap == null || bitmap.isRecycled) return null
        val x = (normOffset.x.coerceIn(0f, 1f) * (bitmap.width - 1)).roundToInt()
        val y = (normOffset.y.coerceIn(0f, 1f) * (bitmap.height - 1)).roundToInt()
        return Color(bitmap.getPixel(x, y))
    }

    private fun readExifRotation(context: Context, uri: Uri): Int {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        }.getOrDefault(0)
    }

    private fun computeInSampleSize(rawW: Int, rawH: Int, maxDim: Int): Int {
        var sample = 1
        while ((rawW / (sample * 2)) >= maxDim || (rawH / (sample * 2)) >= maxDim) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    private fun downscaleIfNeeded(bmp: Bitmap, maxDim: Int): Bitmap {
        val m = max(bmp.width, bmp.height)
        if (m <= maxDim) return bmp
        val ratio = maxDim.toFloat() / m.toFloat()
        val w = (bmp.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (bmp.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bmp, w, h, true).also {
            if (it != bmp) bmp.recycle()
        }
    }

    /**
     * Fast integer stack blur suitable for real-time gradient blur preview and export.
     */
    private fun stackBlur(sentBitmap: Bitmap, radius: Int): Bitmap {
        val bitmap = sentBitmap.copy(Bitmap.Config.ARGB_8888, true)
        if (radius < 1) return bitmap

        val w = bitmap.width
        val h = bitmap.height
        val pix = IntArray(w * h)
        bitmap.getPixels(pix, 0, w, 0, 0, w, h)

        val wm = w - 1
        val hm = h - 1
        val wh = w * h
        val div = radius + radius + 1

        val r = IntArray(wh)
        val g = IntArray(wh)
        val b = IntArray(wh)
        var rsum: Int
        var gsum: Int
        var bsum: Int
        var x: Int
        var y: Int
        var i: Int
        var p: Int
        var yp: Int
        var yi: Int
        var yw: Int
        val vmin = IntArray(max(w, h))

        var divsum = (div + 1) shr 1
        divsum *= divsum
        val dv = IntArray(256 * divsum)
        i = 0
        while (i < 256 * divsum) {
            dv[i] = i / divsum
            i++
        }

        yi = 0
        yw = 0
        val stack = Array(div) { IntArray(3) }
        var stackpointer: Int
        var stackstart: Int
        var sir: IntArray
        var rbs: Int
        val r1 = radius + 1
        var routsum: Int
        var goutsum: Int
        var boutsum: Int
        var rinsum: Int
        var ginsum: Int
        var binsum: Int

        y = 0
        while (y < h) {
            bsum = 0
            gsum = 0
            rsum = 0
            boutsum = 0
            goutsum = 0
            routsum = 0
            binsum = 0
            ginsum = 0
            rinsum = 0
            i = -radius
            while (i <= radius) {
                p = pix[yi + min(wm, max(i, 0))]
                sir = stack[i + radius]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = p and 0x0000ff
                rbs = r1 - kotlin.math.abs(i)
                rsum += sir[0] * rbs
                gsum += sir[1] * rbs
                bsum += sir[2] * rbs
                if (i > 0) {
                    rinsum += sir[0]
                    ginsum += sir[1]
                    binsum += sir[2]
                } else {
                    routsum += sir[0]
                    goutsum += sir[1]
                    boutsum += sir[2]
                }
                i++
            }
            stackpointer = radius
            x = 0
            while (x < w) {
                r[yi] = dv[rsum]
                g[yi] = dv[gsum]
                b[yi] = dv[bsum]
                rsum -= routsum
                gsum -= goutsum
                bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]
                goutsum -= sir[1]
                boutsum -= sir[2]
                if (y == 0) vmin[x] = min(x + radius + 1, wm)
                p = pix[yw + vmin[x]]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = p and 0x0000ff
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
                rsum += rinsum
                gsum += ginsum
                bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer % div]
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
                rinsum -= sir[0]
                ginsum -= sir[1]
                binsum -= sir[2]
                yi++
                x++
            }
            yw += w
            y++
        }
        x = 0
        while (x < w) {
            bsum = 0
            gsum = 0
            rsum = 0
            boutsum = 0
            goutsum = 0
            routsum = 0
            binsum = 0
            ginsum = 0
            rinsum = 0
            yp = -radius * w
            i = -radius
            while (i <= radius) {
                yi = max(0, yp) + x
                sir = stack[i + radius]
                sir[0] = r[yi]
                sir[1] = g[yi]
                sir[2] = b[yi]
                rbs = r1 - kotlin.math.abs(i)
                rsum += r[yi] * rbs
                gsum += g[yi] * rbs
                bsum += b[yi] * rbs
                if (i > 0) {
                    rinsum += sir[0]
                    ginsum += sir[1]
                    binsum += sir[2]
                } else {
                    routsum += sir[0]
                    goutsum += sir[1]
                    boutsum += sir[2]
                }
                if (i < hm) yp += w
                i++
            }
            yi = x
            stackpointer = radius
            y = 0
            while (y < h) {
                pix[yi] = (-0x1000000 and pix[yi]) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
                rsum -= routsum
                gsum -= goutsum
                bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]
                goutsum -= sir[1]
                boutsum -= sir[2]
                if (x == 0) vmin[y] = min(y + r1, hm) * w
                p = x + vmin[y]
                sir[0] = r[p]
                sir[1] = g[p]
                sir[2] = b[p]
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
                rsum += rinsum
                gsum += ginsum
                bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer]
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
                rinsum -= sir[0]
                ginsum -= sir[1]
                binsum -= sir[2]
                yi += w
                y++
            }
            x++
        }
        bitmap.setPixels(pix, 0, w, 0, 0, w, h)
        return bitmap
    }
}
