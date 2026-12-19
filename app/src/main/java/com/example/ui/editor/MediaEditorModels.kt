package com.example.ui.editor

import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

enum class EditorMainTab {
    NONE,
    CROP,
    MARKUP,
    TUNE
}

enum class MarkupSubTab(val label: String) {
    DRAW("РИСУНОК"),
    STICKERS("СТИКЕРЫ"),
    TEXT("ТЕКСТ")
}

enum class TuneSubTab {
    SLIDERS,
    CURVES,
    BLUR
}

enum class ColorPickerTab(val label: String) {
    PALETTE("ПАЛИТРА"),
    SPECTRUM("СПЕКТР"),
    SCALE("ШКАЛА")
}

enum class GradientBlurMode(val label: String) {
    OFF("Откл."),
    RADIAL("Радиальное"),
    LINEAR("Линейное")
}

enum class BrushToolType {
    PEN,
    ARROW,
    MARKER,
    NEON,
    BLUR_TOOL,
    ERASER
}

enum class EditorShapeType(val label: String) {
    CIRCLE("Круг"),
    RECTANGLE("Прямоугольник"),
    STAR("Звезда"),
    CLOUD("Облако"),
    ARROW("Стрелка")
}

enum class EditorTextBgStyle {
    FILLED_DARK,
    FILLED_COLOR,
    OUTLINE,
    TRANSPARENT
}

enum class EditorTextAlignment {
    LEFT,
    CENTER,
    RIGHT
}

enum class CurveChannel(val label: String, val dotColor: Color) {
    ALL("Все", Color.White),
    RED("Красный", Color(0xFFFF453A)),
    GREEN("Зелёный", Color(0xFF32D74B)),
    BLUE("Синий", Color(0xFF0A84FF))
}

data class MediaCropState(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
    val straightenerDegrees: Float = 0f,
    val quarterTurns: Int = 0,
    val flipHorizontal: Boolean = false
) {
    val isModified: Boolean
        get() = left > 0.005f || top > 0.005f || right < 0.995f || bottom < 0.995f ||
            kotlin.math.abs(straightenerDegrees) > 0.05f || (quarterTurns % 4) != 0 || flipHorizontal
}

data class BlurRegionState(
    val mode: GradientBlurMode = GradientBlurMode.OFF,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val innerRadius: Float = 0.18f,
    val outerRadius: Float = 0.42f,
    val angleDegrees: Float = 0f,
    val intensity: Float = 0.72f
) {
    val isActive: Boolean get() = mode != GradientBlurMode.OFF && intensity > 0.02f
}

/**
 * 5-anchor spline control points for x = [0.00, 0.25, 0.50, 0.75, 1.00]
 */
data class CurveChannelsState(
    val all: List<Float> = listOf(0f, 0.25f, 0.50f, 0.75f, 1f),
    val red: List<Float> = listOf(0f, 0.25f, 0.50f, 0.75f, 1f),
    val green: List<Float> = listOf(0f, 0.25f, 0.50f, 0.75f, 1f),
    val blue: List<Float> = listOf(0f, 0.25f, 0.50f, 0.75f, 1f)
) {
    fun pointsFor(channel: CurveChannel): List<Float> = when (channel) {
        CurveChannel.ALL -> all
        CurveChannel.RED -> red
        CurveChannel.GREEN -> green
        CurveChannel.BLUE -> blue
    }

    fun withChannelPoints(channel: CurveChannel, points: List<Float>): CurveChannelsState = when (channel) {
        CurveChannel.ALL -> copy(all = points)
        CurveChannel.RED -> copy(red = points)
        CurveChannel.GREEN -> copy(green = points)
        CurveChannel.BLUE -> copy(blue = points)
    }

    val isModified: Boolean
        get() {
            val defaultPts = listOf(0f, 0.25f, 0.50f, 0.75f, 1f)
            fun differs(pts: List<Float>) = pts.zip(defaultPts).any { (a, b) -> a != b }
            return differs(all) || differs(red) || differs(green) || differs(blue)
        }
}

data class MediaTuneState(
    val enhance: Float = 0f,        // 0f..100f
    val exposure: Float = 0f,       // -100f..100f
    val contrast: Float = 0f,       // -100f..100f
    val saturation: Float = 0f,     // -100f..100f
    val warmth: Float = 0f,         // -100f..100f
    val fade: Float = 0f,           // 0f..100f
    val vignette: Float = 0f,       // 0f..100f
    val grain: Float = 0f,          // 0f..100f
    val sharpen: Float = 0f,        // 0f..100f
    val highlights: Float = 0f,     // -100f..100f
    val shadows: Float = 0f,        // -100f..100f
    val shadowsTintColor: Int = 0,  // 0 = Off, ARGB int otherwise
    val highlightsTintColor: Int = 0, // 0 = Off, ARGB int otherwise
    val curves: CurveChannelsState = CurveChannelsState()
) {
    val isModified: Boolean
        get() = enhance > 0f ||
            kotlin.math.abs(exposure) > 0f ||
            kotlin.math.abs(contrast) > 0f ||
            kotlin.math.abs(saturation) > 0f ||
            kotlin.math.abs(warmth) > 0f ||
            fade > 0f ||
            vignette > 0f ||
            grain > 0f ||
            sharpen > 0f ||
            kotlin.math.abs(highlights) > 0f ||
            kotlin.math.abs(shadows) > 0f ||
            shadowsTintColor != 0 ||
            highlightsTintColor != 0 ||
            curves.isModified
}

/**
 * Normalized stroke path in canvas space (0f..1f relative to media bounds) so strokes
 * scale seamlessly between preview screen size and exported full-resolution bitmap.
 */
data class BrushStrokeItem(
    val id: String = UUID.randomUUID().toString(),
    val normalizedPoints: List<Offset>,
    val colorArgb: Int,
    val strokeWidthNorm: Float, // relative to min(width, height), e.g. 0.012f
    val toolType: BrushToolType
)

data class EditorShapeItem(
    val id: String = UUID.randomUUID().toString(),
    val type: EditorShapeType,
    val centerNorm: Offset = Offset(0.5f, 0.45f),
    val widthNorm: Float = 0.30f,
    val heightNorm: Float = 0.24f,
    val rotationDegrees: Float = 0f,
    val colorArgb: Int,
    val strokeWidthNorm: Float = 0.014f,
    val filled: Boolean = false
)

data class EditorTextItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val centerNorm: Offset = Offset(0.5f, 0.48f),
    val scale: Float = 1f,
    val rotationDegrees: Float = 0f,
    val colorArgb: Int = Color.White.toArgb(),
    val fontName: String = "Mono-serif",
    val alignment: EditorTextAlignment = EditorTextAlignment.CENTER,
    val bgStyle: EditorTextBgStyle = EditorTextBgStyle.FILLED_DARK
)

data class EditorStickerItem(
    val id: String = UUID.randomUUID().toString(),
    val content: String,
    val centerNorm: Offset = Offset(0.5f, 0.48f),
    val scale: Float = 1f,
    val rotationDegrees: Float = 0f
)

data class MediaEditSnapshot(
    val crop: MediaCropState = MediaCropState(),
    val blur: BlurRegionState = BlurRegionState(),
    val tune: MediaTuneState = MediaTuneState(),
    val strokes: List<BrushStrokeItem> = emptyList(),
    val shapes: List<EditorShapeItem> = emptyList(),
    val texts: List<EditorTextItem> = emptyList(),
    val stickers: List<EditorStickerItem> = emptyList()
) {
    val hasVisualEdits: Boolean
        get() = crop.isModified ||
            blur.isActive ||
            tune.isModified ||
            strokes.isNotEmpty() ||
            shapes.isNotEmpty() ||
            texts.isNotEmpty() ||
            stickers.isNotEmpty()
}

data class VideoEditState(
    val durationMs: Long = 0L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val isMuted: Boolean = false,
    val qualityLevel: Float = 0.55f,
    val qualitySelected: Boolean = false
) {
    val isTrimmed: Boolean
        get() = trimStartMs > 0L || trimEndMs in 1 until durationMs

    val effectiveDurationMs: Long
        get() = if (trimEndMs > trimStartMs) trimEndMs - trimStartMs else durationMs

    val targetShortSide: Int
        get() = 480 + (qualityLevel.coerceIn(0f, 1f) * 300).roundToInt() * 2

    val isHdQuality: Boolean
        get() = targetShortSide >= 720
}

data class MediaSourceItem(
    val id: String,
    val uri: Uri,
    val displayName: String,
    val isVideo: Boolean,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val dateAddedSec: Long = 0L
)

data class MediaItemDraft(
    val source: MediaSourceItem,
    val snapshot: MediaEditSnapshot = MediaEditSnapshot(),
    val undoStack: List<MediaEditSnapshot> = emptyList(),
    val videoState: VideoEditState = VideoEditState(
        durationMs = source.durationMs,
        trimStartMs = 0L,
        trimEndMs = source.durationMs
    ),
    val isHdPhoto: Boolean = false
) {
    val canUndo: Boolean get() = undoStack.isNotEmpty()

    val hasAnyChanges: Boolean
        get() = snapshot.hasVisualEdits ||
            (source.isVideo && (videoState.isTrimmed || videoState.isMuted || videoState.qualitySelected))

    fun pushSnapshot(nextSnapshot: MediaEditSnapshot): MediaItemDraft {
        if (nextSnapshot == snapshot) return this
        return copy(
            snapshot = nextSnapshot,
            undoStack = (undoStack + snapshot).takeLast(40)
        )
    }

    fun undo(): MediaItemDraft {
        if (undoStack.isEmpty()) return this
        val prev = undoStack.last()
        return copy(
            snapshot = prev,
            undoStack = undoStack.dropLast(1)
        )
    }

    fun clearAllMarkup(): MediaItemDraft {
        val cleared = snapshot.copy(
            strokes = emptyList(),
            shapes = emptyList(),
            texts = emptyList(),
            stickers = emptyList(),
            blur = BlurRegionState()
        )
        return pushSnapshot(cleared)
    }
}

data class BatchSendOptions(
    val sendWithoutCompression: Boolean = false,
    val sendWithoutGrouping: Boolean = false,
    val hideWithSpoiler: Boolean = false
)

data class EditedMediaAttachmentPayload(
    val originalUri: Uri,
    val renderedUri: Uri,
    val displayName: String,
    val isVideo: Boolean,
    val caption: String,
    val isHd: Boolean,
    val sendWithoutCompression: Boolean,
    val hideWithSpoiler: Boolean,
    val groupId: String?,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val videoMuted: Boolean = false,
    val videoQualityLevel: Float = 0.55f,
    val hasVisualEdits: Boolean = false
)

object MediaEditorMath {

    /**
     * Evaluates a smooth piecewise cubic / Catmull-Rom spline over the 5 anchor points
     * at x = [0.00, 0.25, 0.50, 0.75, 1.00] and returns y in 0f..1f.
     */
    fun evaluateCurve(points: List<Float>, xInput: Float): Float {
        if (points.size < 5) return xInput.coerceIn(0f, 1f)
        val x = xInput.coerceIn(0f, 1f)
        val segFloat = x * 4f
        val idx = segFloat.toInt().coerceIn(0, 3)
        val t = (segFloat - idx).coerceIn(0f, 1f)

        // Extrapolate endpoint tangents so an untouched channel stays exactly linear.
        val p0 = if (idx == 0) 2f * points[0] - points[1] else points[idx - 1]
        val p1 = points[idx]
        val p2 = points[(idx + 1).coerceAtMost(4)]
        val p3 = if (idx == 3) 2f * points[4] - points[3] else points[idx + 2]

        val t2 = t * t
        val t3 = t2 * t
        val y = 0.5f * (
            (2f * p1) +
                (-p0 + p2) * t +
                (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
                (-p0 + 3f * p1 - 3f * p2 + p3) * t3
            )
        return y.coerceIn(0f, 1f)
    }

    /**
     * Builds a 256-entry LUT combining the master "All" curve and the per-channel curve.
     */
    fun buildCombinedChannelLut(allPoints: List<Float>, channelPoints: List<Float>): IntArray {
        val lut = IntArray(256)
        for (i in 0..255) {
            val x = i / 255f
            val masterY = evaluateCurve(allPoints, x)
            val finalY = evaluateCurve(channelPoints, masterY)
            lut[i] = (finalY * 255f).roundToInt().coerceIn(0, 255)
        }
        return lut
    }

    /**
     * Builds a 4x5 Android ColorMatrix float array matching the Tune sliders.
     */
    fun buildTuneColorMatrixValues(tune: MediaTuneState): FloatArray {
        val enhanceNorm = (tune.enhance / 100f).coerceIn(0f, 1f)
        val exposureStops = (tune.exposure / 100f) * 0.65f
        val exposureScale = 1f + exposureStops + enhanceNorm * 0.08f
        val exposureOffset = (tune.exposure / 100f) * 30f

        val contrastFactor = (1f + (tune.contrast / 100f) * 0.85f + enhanceNorm * 0.20f).coerceIn(0.2f, 2.4f)
        val contrastTranslate = 128f * (1f - contrastFactor)

        val satFactor = (1f + (tune.saturation / 100f) + enhanceNorm * 0.28f).coerceIn(0f, 2.5f)
        val warmthNorm = (tune.warmth / 100f).coerceIn(-1f, 1f)
        val fadeNorm = (tune.fade / 100f).coerceIn(0f, 1f)
        val fadeScale = 1f - fadeNorm * 0.22f
        val fadeLift = fadeNorm * 38f

        val rGain = exposureScale * contrastFactor * fadeScale * (1f + warmthNorm * 0.14f)
        val gGain = exposureScale * contrastFactor * fadeScale * (1f + warmthNorm * 0.03f)
        val bGain = exposureScale * contrastFactor * fadeScale * (1f - warmthNorm * 0.16f)

        // Saturation luminance weights (Rec. 709)
        val rw = 0.2126f
        val gw = 0.7152f
        val bw = 0.0722f
        val invSat = 1f - satFactor

        val sr = invSat * rw
        val sg = invSat * gw
        val sb = invSat * bw

        val translate = exposureOffset + contrastTranslate + fadeLift

        return floatArrayOf(
            (sr + satFactor) * rGain, sg * rGain, sb * rGain, 0f, translate,
            sr * gGain, (sg + satFactor) * gGain, sb * gGain, 0f, translate,
            sr * bGain, sg * bGain, (sb + satFactor) * bGain, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    }

    fun formatDurationMinSec(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%d:%02d", mins, secs)
    }

    fun formatMediaMetadataLine(
        draft: MediaItemDraft,
        options: BatchSendOptions
    ): String {
        val src = draft.source
        val w = if (src.width > 0) src.width else 1080
        val h = if (src.height > 0) src.height else 1920
        val baseBytes = if (src.sizeBytes > 0L) src.sizeBytes else 2_400_000L

        return if (src.isVideo) {
            val durMs = draft.videoState.effectiveDurationMs.coerceAtLeast(1000L)
            val ratio = if (src.durationMs > 0L) (durMs.toFloat() / src.durationMs.toFloat()).coerceIn(0.05f, 1f) else 1f
            val qualityScale = when {
                options.sendWithoutCompression -> 1.0f
                !draft.videoState.qualitySelected -> 1f
                else -> 0.35f + draft.videoState.qualityLevel * 0.65f
            }
            val estMb = (baseBytes * ratio * qualityScale) / (1024f * 1024f)
            val estStr = String.format(Locale("ru"), "~%.1f MB", estMb.coerceAtLeast(0.1f))
            "${w}x${h}, ${formatDurationMinSec(durMs)}, $estStr"
        } else {
            val scale = when {
                options.sendWithoutCompression -> 1.0f
                draft.isHdPhoto -> 0.72f
                else -> 0.38f
            }
            val estBytes = (baseBytes * scale).toLong().coerceAtLeast(32_768L)
            val sizeStr = if (estBytes >= 1024L * 1024L) {
                String.format(Locale("ru"), "~%.1f MB", estBytes / (1024f * 1024f))
            } else {
                String.format(Locale("ru"), "~%d KB", estBytes / 1024L)
            }
            "${w}x${h}, $sizeStr"
        }
    }
}
