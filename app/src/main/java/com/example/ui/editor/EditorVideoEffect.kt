package com.example.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import kotlin.math.cos
import kotlin.math.sin

/** Publish immutable parameters to Media3's GL thread without restarting playback. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class EditorVideoEffect(tune: MediaTuneState, blur: BlurRegionState) : GlEffect {
    private data class Settings(val tune: MediaTuneState, val blur: BlurRegionState)
    @Volatile private var settings = Settings(tune, blur)

    fun update(tune: MediaTuneState, blur: BlurRegionState) {
        if (settings.tune != tune || settings.blur != blur) settings = Settings(tune, blur)
    }

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): BaseGlShaderProgram =
        try { Program(context, useHdr) } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException.from(e)
        }

    private inner class Program(context: Context, hdr: Boolean) : BaseGlShaderProgram(hdr, 1) {
        private val shader = GlProgram(context, "editor/tune.vert", "editor/tune.frag")
        private val lookup = Bitmap.createBitmap(256, 1, Bitmap.Config.ARGB_8888)
        private val texture = GlUtil.createTexture(256, 1, false)
        private var applied: Settings? = null

        init {
            shader.setBufferAttribute("position", GlUtil.getNormalizedCoordinateBounds(), 4)
        }

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            shader.setFloatsUniform("frameSize", floatArrayOf(inputWidth.toFloat(), inputHeight.toFloat()))
            return Size(inputWidth, inputHeight)
        }

        private fun applySettings(next: Settings) {
            val (tune, blur) = next
            if (applied?.tune?.curves != tune.curves) {
                lookup.setPixels(EditorCurves.table(tune.curves), 0, 256, 0, 0, 256, 1)
                GlUtil.setTexture(texture, lookup)
            }
            val matrix = MediaEditorMath.buildTuneColorMatrixValues(tune)
            for (i in 0..2) {
                val j = i * 5
                shader.setFloatsUniform("row$i", floatArrayOf(matrix[j], matrix[j+1], matrix[j+2], matrix[j+4] / 255f))
            }
            fun tint(color: Int) = FloatArray(3) { c ->
                if (color == 0) 0f else (((color ushr (16 - c * 8)) and 255) - 128) * (0.28f / 255f)
            }
            shader.setFloatsUniform("darkTint", tint(tune.shadowsTintColor))
            shader.setFloatsUniform("lightTint", tint(tune.highlightsTintColor))
            shader.setFloatsUniform("adjust", floatArrayOf(
                tune.shadows * 0.58f / 255f, tune.highlights * 0.58f / 255f,
                tune.grain * 0.36f / 255f, tune.sharpen * 0.009f
            ))
            shader.setFloatUniform("vignette", tune.vignette * 2.1f / 255f)
            val angle = Math.toRadians(blur.angleDegrees.toDouble())
            shader.setFloatsUniform("region", floatArrayOf(blur.centerX, blur.centerY, blur.innerRadius, blur.outerRadius))
            shader.setFloatsUniform("focus", floatArrayOf(
                if (blur.isActive) blur.intensity else 0f,
                if (blur.mode == GradientBlurMode.RADIAL) 1f else 0f,
                sin(angle).toFloat(), cos(angle).toFloat()
            ))
            shader.setIntUniform("neutral", if (!tune.isModified && !blur.isActive) 1 else 0)
            applied = next
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                shader.use()
                val next = settings
                if (applied !== next) applySettings(next)
                shader.setSamplerTexIdUniform("sourceFrame", inputTexId, 0)
                shader.setSamplerTexIdUniform("curveTable", texture, 1)
                shader.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException.from(e, presentationTimeUs)
            }
        }

        override fun release() {
            try {
                GlUtil.deleteTexture(texture)
                shader.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException.from(e)
            } finally {
                lookup.recycle()
                super.release()
            }
        }
    }
}
