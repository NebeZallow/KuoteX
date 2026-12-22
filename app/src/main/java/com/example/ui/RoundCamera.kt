package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.util.Rational
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.MirrorMode
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.ExperimentalPersistentRecording
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

internal enum class RoundCameraState { IDLE, STARTING, RECORDING, FINALIZING }

internal class RoundCameraController(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val onSend: (File) -> Unit
) {
    private class Session {
        var recording: Recording? = null
        var sendOnFinalize = true
    }

    private var session: Session? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var previewView: PreviewView? = null
    private var previewUseCase: Preview? = null
    private var videoUseCase: VideoCapture<Recorder>? = null
    private var camera: Camera? = null
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private var frontCamera = true

    var state by mutableStateOf(RoundCameraState.IDLE)
        private set
    var locked by mutableStateOf(false)
        private set
    var seconds by mutableIntStateOf(0)
        private set
    var canSwitch by mutableStateOf(false)
        private set
    var hasFlash by mutableStateOf(false)
        private set
    var torchEnabled by mutableStateOf(false)
        private set

    fun begin(lockImmediately: Boolean) {
        if (state != RoundCameraState.IDLE) return
        seconds = 0
        locked = lockImmediately
        session = Session()
        state = RoundCameraState.STARTING
    }

    fun attach(view: PreviewView) {
        val current = session ?: return
        if (state != RoundCameraState.STARTING || previewView === view) return
        previewView = view
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (session === current && previewView === view && state == RoundCameraState.STARTING) {
                runCatching {
                    cameraProvider = future.get()
                    val provider = checkNotNull(cameraProvider)
                    val front = provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                    val rear = provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                    check(front || rear)
                    canSwitch = front && rear
                    if (!canSwitch) frontCamera = front
                    val recorder = Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(Quality.SD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
                        .build()
                    videoUseCase = VideoCapture.Builder(recorder)
                        .setMirrorMode(MirrorMode.MIRROR_MODE_ON_FRONT_ONLY)
                        .build()
                    bindCamera()
                    startRecording(current, recorder)
                }.onFailure {
                    Log.w("RoundCamera", "Camera initialization failed", it)
                    cancel()
                    notice("Не удалось открыть камеру и микрофон")
                }
            }
        }, mainExecutor)
    }

    private fun bindCamera() {
        val provider = checkNotNull(cameraProvider)
        val view = checkNotNull(previewView)
        val video = checkNotNull(videoUseCase)
        val rotation = view.display?.rotation ?: android.view.Surface.ROTATION_0
        val selector = if (frontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val preview = Preview.Builder().setTargetRotation(rotation).build().also {
            it.surfaceProvider = view.surfaceProvider
        }
        video.targetRotation = rotation
        previewUseCase = preview
        // Keep the camera viewfinder and encoded MP4 centered on the same square.
        val group = UseCaseGroup.Builder()
            .setViewPort(ViewPort.Builder(Rational(1, 1), rotation).setScaleType(ViewPort.FILL_CENTER).build())
            .addUseCase(preview)
            .addUseCase(video)
            .build()
        camera = provider.bindToLifecycle(owner, selector, group)
        hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
        torchEnabled = false
    }

    @androidx.annotation.OptIn(ExperimentalPersistentRecording::class)
    @SuppressLint("MissingPermission") // Both permissions are checked before beginning the session.
    private fun startRecording(current: Session, recorder: Recorder) {
        val file = File.createTempFile("kx_video_note_", ".mp4", context.cacheDir)
        try {
            current.recording = recorder.prepareRecording(
                context, FileOutputOptions.Builder(file).setDurationLimitMillis(MAX_MS).build()
            ).withAudioEnabled().asPersistentRecording().start(mainExecutor) { event ->
                when (event) {
                    is VideoRecordEvent.Finalize -> {
                        current.recording = null
                        val isCurrent = session === current
                        val maySend = isCurrent && current.sendOnFinalize &&
                            owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                        val completed = event.error == VideoRecordEvent.Finalize.ERROR_NONE ||
                            event.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED
                        val duration = TimeUnit.NANOSECONDS.toMillis(event.recordingStats.recordedDurationNanos)
                        val withAudio = event.recordingStats.audioStats.audioBytesRecorded > 0
                        if (isCurrent) reset()
                        if (maySend && completed && withAudio && duration >= MIN_MS && file.length() > 0) {
                            onSend(file)
                        } else {
                            file.delete()
                            if (maySend) {
                                when {
                                    event.error == VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA ||
                                        (completed && duration < MIN_MS) -> notice("Запись слишком короткая")
                                    completed && !withAudio -> notice("Не удалось записать звук. Проверьте микрофон")
                                    else -> notice("Не удалось сохранить видеокружок")
                                }
                            }
                        }
                    }
                    is VideoRecordEvent.Start -> {
                        if (session === current && state == RoundCameraState.STARTING) state = RoundCameraState.RECORDING
                    }
                    is VideoRecordEvent.Status -> {
                        if (session === current) {
                            seconds = TimeUnit.NANOSECONDS.toSeconds(event.recordingStats.recordedDurationNanos).toInt()
                        }
                    }
                }
            }
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    fun lock() {
        if (state == RoundCameraState.STARTING || state == RoundCameraState.RECORDING) locked = true
    }

    fun finish() {
        val current = session ?: return
        if (state == RoundCameraState.FINALIZING) return
        if (state == RoundCameraState.STARTING || current.recording == null) {
            cancel()
            notice("Запись слишком короткая")
            return
        }
        state = RoundCameraState.FINALIZING
        current.recording?.stop()
    }

    fun cancel() {
        val current = session ?: return
        current.sendOnFinalize = false
        current.recording?.close()
        current.recording = null
        reset()
    }

    fun timeout() {
        if (state == RoundCameraState.STARTING || state == RoundCameraState.FINALIZING) {
            cancel()
            notice("Камера не ответила. Попробуйте ещё раз")
        }
    }

    fun switchCamera() {
        if (!canSwitch || state != RoundCameraState.RECORDING) return
        unbind()
        frontCamera = !frontCamera
        runCatching { bindCamera() }.onFailure {
            unbind()
            frontCamera = !frontCamera
            if (runCatching { bindCamera() }.isFailure) {
                cancel()
                notice("Камера недоступна")
            } else {
                notice("Не удалось переключить камеру")
            }
        }
    }

    fun toggleTorch() {
        val activeCamera = camera?.takeIf { hasFlash } ?: return
        val enabled = !torchEnabled
        val result = activeCamera.cameraControl.enableTorch(enabled)
        result.addListener({
            if (camera === activeCamera) {
                if (runCatching { result.get() }.isSuccess) torchEnabled = enabled
                else notice("Подсветка недоступна")
            }
        }, mainExecutor)
    }

    fun zoom(scale: Float) {
        val activeCamera = camera ?: return
        val zoom = activeCamera.cameraInfo.zoomState.value ?: return
        activeCamera.cameraControl.setZoomRatio((zoom.zoomRatio * scale).coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio))
    }

    private fun unbind() {
        camera?.takeIf { torchEnabled }?.cameraControl?.enableTorch(false)
        camera = null
        cameraProvider?.let { provider ->
            val useCases = listOfNotNull(previewUseCase, videoUseCase)
            if (useCases.isNotEmpty()) provider.unbind(*useCases.toTypedArray())
        }
        previewUseCase = null
        hasFlash = false
        torchEnabled = false
    }

    private fun reset() {
        session = null
        unbind()
        previewView = null
        videoUseCase = null
        canSwitch = false
        locked = false
        state = RoundCameraState.IDLE
    }

    private fun notice(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    companion object {
        private const val MIN_MS = 500L
        private const val MAX_MS = 60_000L
    }
}

@Composable
internal fun rememberRoundCamera(
    chatId: String,
    uid: String?,
    onSend: (File, String) -> Unit
): Pair<RoundCameraController, (Boolean) -> Unit> {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val send by rememberUpdatedState(onSend)
    val controller = remember(context, owner, chatId, uid) {
        RoundCameraController(context.applicationContext, owner) { file ->
            if (uid != null) send(file, uid) else file.delete()
        }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val granted = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            .all { permission -> context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED }
        Toast.makeText(
            context,
            if (granted) "Удерживайте кнопку камеры для записи" else "Для видеокружка нужны камера и микрофон",
            Toast.LENGTH_LONG
        ).show()
    }
    DisposableEffect(owner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) controller.cancel()
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            controller.cancel()
        }
    }
    val begin: (Boolean) -> Unit = { lockImmediately ->
        if (uid != null) {
            val missing = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                .filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (missing.isEmpty()) controller.begin(lockImmediately) else permissions.launch(missing.toTypedArray())
        }
    }
    return controller to begin
}

@Composable
internal fun RoundCameraOverlay(controller: RoundCameraController, modifier: Modifier = Modifier) {
    val state = controller.state
    if (state == RoundCameraState.IDLE) return
    BackHandler { controller.cancel() }
    LaunchedEffect(state) {
        if (state == RoundCameraState.STARTING || state == RoundCameraState.FINALIZING) {
            delay(10_000)
            controller.timeout()
        }
    }
    Box(
        modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.80f))
            .semantics { paneTitle = "Запись видеокружка" }
    ) {
        // Consume touches behind the recorder while allowing the composer to finish an existing hold.
        Box(Modifier.matchParentSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent().changes.forEach { it.consume() }
            }
        })
        Column(
            Modifier.align(Alignment.Center).safeDrawingPadding().padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Видеокружок", color = Color.White, style = MaterialTheme.typography.titleMedium)
            Box(
                Modifier.widthIn(max = 288.dp).fillMaxWidth().aspectRatio(1f).clip(CircleShape)
                    .background(Color.Black)
                    .pointerInput(controller) {
                        detectTransformGestures { _, _, zoom, _ -> if (zoom != 1f) controller.zoom(zoom) }
                    },
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                        }.also { preview -> preview.doOnLayout { controller.attach(preview) } }
                    }
                )
                if (state == RoundCameraState.STARTING || state == RoundCameraState.FINALIZING) {
                    CircularProgressIndicator()
                }
            }
            Text(
                when (state) {
                    RoundCameraState.STARTING -> "Подключаем камеру…"
                    RoundCameraState.FINALIZING -> "Сохраняем запись…"
                    else -> String.format(Locale.ROOT, "%d:%02d / 1:00", controller.seconds / 60, controller.seconds % 60)
                },
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalIconButton(
                    onClick = controller::switchCamera,
                    enabled = controller.canSwitch && state == RoundCameraState.RECORDING,
                    modifier = Modifier.testTag("video_note_switch_camera")
                ) { Icon(Icons.Filled.Cameraswitch, "Переключить камеру") }
                if (controller.hasFlash) {
                    FilledTonalIconButton(
                        onClick = controller::toggleTorch,
                        enabled = state == RoundCameraState.RECORDING
                    ) {
                        Icon(
                            if (controller.torchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                            if (controller.torchEnabled) "Выключить подсветку" else "Включить подсветку"
                        )
                    }
                }
            }
            if (!controller.locked && state != RoundCameraState.FINALIZING) {
                Text("Отпустите для отправки", color = Color.White)
                Text("← отмена   ↑ запись без удержания", color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalIconButton(onClick = controller::cancel, modifier = Modifier.testTag("video_note_cancel")) {
                    Icon(Icons.Filled.Close, "Отменить запись")
                }
                if (!controller.locked && state != RoundCameraState.FINALIZING) {
                    FilledTonalIconButton(onClick = controller::lock) { Icon(Icons.Filled.Lock, "Запись без удержания") }
                }
                if (controller.locked) {
                    FilledIconButton(
                        onClick = controller::finish,
                        enabled = state == RoundCameraState.RECORDING,
                        modifier = Modifier.testTag("video_note_send")
                    ) { Icon(Icons.AutoMirrored.Filled.Send, "Отправить видеокружок") }
                }
            }
        }
    }
}
