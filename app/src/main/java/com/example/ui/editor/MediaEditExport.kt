package com.example.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.net.Uri
import android.widget.Toast
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Snapshot the whole selection before suspending. Never fall back to unedited media on errors. */
internal suspend fun exportAndSendMedia(
    context: Context,
    drafts: List<MediaItemDraft>,
    caption: String,
    options: BatchSendOptions,
    hd: Boolean,
    send: (List<EditedMediaAttachmentPayload>, BatchSendOptions) -> Unit
) {
    if (drafts.isEmpty()) return
    val outputs = mutableListOf<File>()
    val group = if (drafts.size > 1 && !options.sendWithoutGrouping) "album_${UUID.randomUUID()}" else null
    val batch = try {
        drafts.mapIndexed { index, draft ->
            val src = draft.source
            val video = draft.videoState
            val changed = draft.snapshot.hasVisualEdits || src.isVideo &&
                (video.isMuted || video.isTrimmed || video.qualitySelected && !options.sendWithoutCompression)
            val uri = when {
                !changed -> src.uri
                src.isVideo -> exportVideo(context, draft, options.sendWithoutCompression)
                else -> {
                    val maxDim = when {
                        options.sendWithoutCompression -> 3200
                        hd || draft.isHdPhoto -> 1920
                        else -> 1440
                    }
                    checkNotNull(MediaBitmapRenderer.renderEditedBitmapToFile(context, src.uri, draft.snapshot, maxDim))
                }
            }
            if (uri != src.uri) outputs += File(requireNotNull(uri.path))
            EditedMediaAttachmentPayload(
                originalUri = src.uri, renderedUri = uri,
                displayName = if (uri == src.uri) src.displayName else src.displayName.substringBeforeLast('.')
                    .ifBlank { "edited" } + if (src.isVideo) ".mp4" else ".jpg",
                isVideo = src.isVideo, caption = if (index == 0) caption else "",
                isHd = if (src.isVideo) video.isHdQuality else hd || draft.isHdPhoto,
                sendWithoutCompression = options.sendWithoutCompression,
                hideWithSpoiler = options.hideWithSpoiler, groupId = group,
                // Clipping and muting are baked in. Reapplying the offsets would trim twice.
                videoQualityLevel = video.qualityLevel, hasVisualEdits = changed
            )
        }
    } catch (failure: Exception) {
        outputs.forEach { it.delete() }
        if (failure is CancellationException) throw failure
        android.util.Log.e("MediaEditExport", "Failed to render selection", failure)
        Toast.makeText(context, "Не удалось обработать медиа. Файлы не отправлены.", Toast.LENGTH_LONG).show()
        return
    }
    send(batch, options)
}

@androidx.annotation.OptIn(UnstableApi::class)
private class Straighten(private val degrees: Float) : MatrixTransformation {
    private val matrix = Matrix()
    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        val aspect = inputWidth.toFloat() / inputHeight
        val rad = Math.toRadians(abs(degrees).toDouble())
        val zoom = (cos(rad) + max(aspect, 1f / aspect) * sin(rad)).toFloat()
        matrix.setScale(aspect, 1f)
        matrix.postRotate(-degrees)
        matrix.postScale(zoom / aspect, zoom)
        return Size(inputWidth, inputHeight)
    }
    override fun getMatrix(presentationTimeUs: Long) = matrix
}

@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun exportVideo(context: Context, draft: MediaItemDraft, originalSize: Boolean): Uri {
    val source = MediaBitmapRenderer.enrichSourceMetadata(context, draft.source)
    val video = draft.videoState
    val snapshot = draft.snapshot
    val crop = snapshot.crop
    val item = MediaItem.Builder().setUri(source.uri)
    if (video.isTrimmed) {
        val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(video.trimStartMs)
        if (video.trimEndMs > video.trimStartMs) clip.setEndPositionMs(video.trimEndMs)
        item.setClippingConfiguration(clip.build())
    }
    val effects = mutableListOf<Effect>()
    if (crop.flipHorizontal || crop.quarterTurns % 4 != 0) {
        effects += ScaleAndRotateTransformation.Builder()
            .setScale(if (crop.flipHorizontal) -1f else 1f, 1f)
            .setRotationDegrees(-90f * crop.quarterTurns).build()
    }
    if (abs(crop.straightenerDegrees) > 0.05f) effects += Straighten(crop.straightenerDegrees)
    if (snapshot.tune.isModified || snapshot.blur.isActive) effects += EditorVideoEffect(snapshot.tune, snapshot.blur)

    val swapped = crop.quarterTurns % 2 != 0
    val width = if (swapped) source.height else source.width
    val height = if (swapped) source.width else source.height
    if (snapshot.strokes.isNotEmpty() || snapshot.texts.isNotEmpty() ||
        snapshot.shapes.isNotEmpty() || snapshot.stickers.isNotEmpty()) {
        val overlay = withContext(Dispatchers.Default) {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                MediaBitmapRenderer.drawMarkupLayers(Canvas(it), width.toFloat(), height.toFloat(), snapshot)
            }
        }
        effects += OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(overlay)))
    }
    if (crop.left != 0f || crop.top != 0f || crop.right != 1f || crop.bottom != 1f) {
        effects += Crop(crop.left * 2 - 1, crop.right * 2 - 1, 1 - crop.bottom * 2, 1 - crop.top * 2)
    }
    if (video.qualitySelected && !originalSize) {
        val shortSide = video.targetShortSide
        val w = width * (crop.right - crop.left)
        val h = height * (crop.bottom - crop.top)
        if (min(w, h) > shortSide) {
            effects += Presentation.createForHeight((h * shortSide / min(w, h) / 2).roundToInt() * 2)
        }
    }

    val edited = EditedMediaItem.Builder(item.build()).setRemoveAudio(video.isMuted)
        .setEffects(Effects(emptyList(), effects)).build()
    val composition = Composition.Builder(EditedMediaItemSequence.Builder(edited).build())
        .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build()
    val output = File(File(context.filesDir, "edited_media").apply { mkdirs() }, "edited_${UUID.randomUUID()}.mp4")
    try {
        withContext(Dispatchers.Main.immediate) {
            val result = CompletableDeferred<Unit>()
            val builder = Transformer.Builder(context)
            if (video.qualitySelected && !originalSize) {
                val quality = video.qualityLevel.coerceIn(0f, 1f)
                val bitrate = 800_000 + (quality * quality * 7_200_000).roundToInt()
                val settings = VideoEncoderSettings.Builder().setBitrate(bitrate).build()
                builder.setEncoderFactory(DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(settings).build())
            }
            val transformer = builder
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        result.complete(Unit)
                    }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        result.completeExceptionally(exportException)
                    }
                }).build()
            try {
                transformer.start(composition, output.absolutePath)
                result.await()
            } finally {
                if (!result.isCompleted) transformer.cancel()
            }
        }
        check(output.length() > 0)
        return Uri.fromFile(output)
    } catch (failure: Exception) {
        output.delete()
        throw failure
    }
}
