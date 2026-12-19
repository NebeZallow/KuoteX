package com.example.ui.editor

import androidx.annotation.Keep

/** A single packed ARGB lookup table for the bitmap renderer and the video shader. */
@Keep
internal object EditorCurves {
    private val nativeAvailable = try {
        System.loadLibrary("kuotex_curves")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    private external fun nativeTable(anchors: FloatArray): IntArray

    fun table(curves: CurveChannelsState): IntArray {
        if (nativeAvailable) {
            val points = curves.all + curves.red + curves.green + curves.blue
            if (points.size == 20) return nativeTable(points.toFloatArray())
        }
        return kotlinTable(curves)
    }

    fun kotlinTable(curves: CurveChannelsState): IntArray {
        val r = MediaEditorMath.buildCombinedChannelLut(curves.all, curves.red)
        val g = MediaEditorMath.buildCombinedChannelLut(curves.all, curves.green)
        val b = MediaEditorMath.buildCombinedChannelLut(curves.all, curves.blue)
        return IntArray(256) { (0xff shl 24) or (r[it] shl 16) or (g[it] shl 8) or b[it] }
    }
}
