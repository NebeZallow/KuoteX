package com.example.ui.call

import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer

/**
 * Jetpack Compose wrapper around org.webrtc.SurfaceViewRenderer with:
 * - Safe EglBase.Context initialization tracking
 * - Hardware outline clipping for rounded PiP / Floating Overlay cards
 * - Z-order control (zOrderMediaOverlay = true for local PiP above remote full-screen surface)
 * - Automatic sink detachment & native release on disposal
 */
@Composable
fun WebRtcVideoSurface(
    eglContext: EglBase.Context?,
    mirror: Boolean,
    zOrderMediaOverlay: Boolean = false,
    cornerRadius: Dp = 0.dp,
    onAttachRenderer: (SurfaceViewRenderer) -> Unit,
    onDetachRenderer: (SurfaceViewRenderer) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val cornerRadiusPx = remember(cornerRadius, density) {
        with(density) { cornerRadius.toPx() }
    }
    var rendererRef by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    var initializedWithContext by remember { mutableStateOf<EglBase.Context?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            rendererRef?.let { renderer ->
                runCatching { onDetachRenderer(renderer) }
                if (initializedWithContext != null) {
                    runCatching { renderer.release() }
                }
            }
            rendererRef = null
            initializedWithContext = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                setZOrderMediaOverlay(zOrderMediaOverlay)
                setZOrderOnTop(false)
                setEnableHardwareScaler(true)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setMirror(mirror)
                if (cornerRadiusPx > 0f) {
                    clipToOutline = true
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
                        }
                    }
                }
                if (eglContext != null) {
                    runCatching {
                        init(eglContext, null)
                        initializedWithContext = eglContext
                        onAttachRenderer(this)
                    }
                }
                rendererRef = this
            }
        },
        update = { renderer ->
            renderer.setMirror(mirror)
            if (eglContext != null && initializedWithContext == null) {
                runCatching {
                    renderer.init(eglContext, null)
                    initializedWithContext = eglContext
                }
            }
            if (initializedWithContext != null) {
                onAttachRenderer(renderer)
            }
        },
        onRelease = { renderer ->
            runCatching { onDetachRenderer(renderer) }
            if (initializedWithContext != null) {
                runCatching { renderer.release() }
            }
            if (rendererRef === renderer) {
                rendererRef = null
                initializedWithContext = null
            }
        }
    )
}
