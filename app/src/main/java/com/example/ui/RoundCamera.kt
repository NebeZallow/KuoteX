package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.util.Log
import android.util.Rational
import android.view.Display
import android.view.Surface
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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

internal enum class RoundCameraState {
    IDLE,
    PREVIEW,
    COUNTDOWN,
    STARTING,
    RECORDING,
    FINALIZING
}

internal class RoundCameraController(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val onSend: (File) -> Unit
) {
    private class Session {
        var recorder: Recorder? = null
        var recording: Recording? = null
        var sendOnFinalize = true
        var streamObserver: Observer<PreviewView.StreamState>? = null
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
    var countdownRemaining by mutableIntStateOf(COUNTDOWN_SECONDS)
        private set
    var countdownProgress by mutableFloatStateOf(1f)
        private set
    var isPreviewStreaming by mutableStateOf(false)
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
        countdownRemaining = COUNTDOWN_SECONDS
        countdownProgress = 1f
        isPreviewStreaming = false
        locked = lockImmediately
        session = Session()
        state = RoundCameraState.PREVIEW
    }

    fun attach(view: PreviewView) {
        val current = session ?: return
        if (state != RoundCameraState.PREVIEW || previewView === view) return
        previewView = view

        val streamObserver = Observer<PreviewView.StreamState> { streamState ->
            if (session !== current) return@Observer
            if (streamState == PreviewView.StreamState.STREAMING) {
                isPreviewStreaming = true
                if (state == RoundCameraState.PREVIEW) {
                    enterCountdown()
                }
            }
        }
        current.streamObserver = streamObserver
        view.previewStreamState.observe(owner, streamObserver)

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (session === current && previewView === view &&
                (state == RoundCameraState.PREVIEW || state == RoundCameraState.COUNTDOWN)
            ) {
                runCatching {
                    cameraProvider = future.get()
                    val provider = checkNotNull(cameraProvider)
                    val front = provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                    val rear = provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                    check(front || rear)
                    canSwitch = front && rear
                    if (!canSwitch) frontCamera = front
                    val recorder = Recorder.Builder()
                        .setQualitySelector(
                            QualitySelector.from(
                                Quality.SD,
                                FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                            )
                        )
                        .build()
                    current.recorder = recorder
                    videoUseCase = VideoCapture.Builder(recorder)
                        .setMirrorMode(MirrorMode.MIRROR_MODE_ON_FRONT_ONLY)
                        .build()
                    bindCamera()
                    if (view.previewStreamState.value == PreviewView.StreamState.STREAMING) {
                        isPreviewStreaming = true
                        enterCountdown()
                    }
                }.onFailure {
                    Log.w("RoundCamera", "Camera initialization failed", it)
                    cancel()
                    notice("Не удалось открыть камеру и микрофон")
                }
            }
        }, mainExecutor)
    }

    internal fun onPreviewWarmupTimeout() {
        val current = session ?: return
        if (state == RoundCameraState.PREVIEW && current.recorder != null) {
            enterCountdown()
        }
    }

    private fun enterCountdown() {
        if (state != RoundCameraState.PREVIEW) return
        countdownRemaining = COUNTDOWN_SECONDS
        countdownProgress = 1f
        state = RoundCameraState.COUNTDOWN
    }

    internal fun updateCountdown(remaining: Int, progress: Float) {
        if (state != RoundCameraState.COUNTDOWN) return
        countdownRemaining = remaining.coerceIn(0, COUNTDOWN_SECONDS)
        countdownProgress = progress.coerceIn(0f, 1f)
    }

    fun startRecordingNow() {
        val current = session ?: return
        val recorder = current.recorder ?: return
        if (state != RoundCameraState.COUNTDOWN && state != RoundCameraState.PREVIEW) return
        state = RoundCameraState.STARTING
        runCatching {
            startRecording(current, recorder)
        }.onFailure {
            Log.w("RoundCamera", "Failed starting recording", it)
            cancel()
            notice("Не удалось начать запись")
        }
    }

    private fun bindCamera() {
        val provider = checkNotNull(cameraProvider)
        val view = checkNotNull(previewView)
        val video = checkNotNull(videoUseCase)
        val rotation = currentDisplayRotation(view)
        val selector = if (frontCamera) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }
        val preview = Preview.Builder().setTargetRotation(rotation).build().also {
            it.surfaceProvider = view.surfaceProvider
        }
        video.targetRotation = rotation
        previewUseCase = preview
        // Keep the camera viewfinder and encoded MP4 centered on the same square.
        val group = UseCaseGroup.Builder()
            .setViewPort(
                ViewPort.Builder(Rational(1, 1), rotation)
                    .setScaleType(ViewPort.FILL_CENTER)
                    .build()
            )
            .addUseCase(preview)
            .addUseCase(video)
            .build()
        camera = provider.bindToLifecycle(owner, selector, group)
        hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
        torchEnabled = false
    }

    private fun currentDisplayRotation(view: PreviewView): Int {
        view.display?.rotation?.let { return it }
        val dm = context.getSystemService(DisplayManager::class.java)
        return dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
    }

    @androidx.annotation.OptIn(ExperimentalPersistentRecording::class)
    @SuppressLint("MissingPermission") // Both permissions are checked before beginning the session.
    private fun startRecording(current: Session, recorder: Recorder) {
        val file = File.createTempFile("kx_video_note_", ".mp4", context.cacheDir)
        try {
            current.recording = recorder.prepareRecording(
                context,
                FileOutputOptions.Builder(file).setDurationLimitMillis(MAX_MS).build()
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
                        if (session === current && state == RoundCameraState.STARTING) {
                            state = RoundCameraState.RECORDING
                        }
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
        if (state == RoundCameraState.PREVIEW ||
            state == RoundCameraState.COUNTDOWN ||
            state == RoundCameraState.STARTING ||
            state == RoundCameraState.RECORDING
        ) {
            locked = true
        }
    }

    fun finish() {
        val current = session ?: return
        if (state == RoundCameraState.FINALIZING) return
        if (state == RoundCameraState.PREVIEW || state == RoundCameraState.COUNTDOWN) {
            cancel()
            notice("Дождитесь конца отсчёта или свайпните вверх для записи без удержания")
            return
        }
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
        if (state == RoundCameraState.PREVIEW ||
            state == RoundCameraState.STARTING ||
            state == RoundCameraState.FINALIZING
        ) {
            cancel()
            notice("Камера не ответила. Попробуйте ещё раз")
        }
    }

    fun switchCamera() {
        if (!canSwitch) return
        if (state != RoundCameraState.RECORDING &&
            state != RoundCameraState.COUNTDOWN &&
            state != RoundCameraState.PREVIEW
        ) return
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
        activeCamera.cameraControl.setZoomRatio(
            (zoom.zoomRatio * scale).coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio)
        )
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
        val current = session
        if (current != null) {
            current.streamObserver?.let { obs ->
                previewView?.previewStreamState?.removeObserver(obs)
            }
            current.streamObserver = null
            current.recorder = null
        }
        session = null
        unbind()
        previewView = null
        videoUseCase = null
        isPreviewStreaming = false
        countdownRemaining = COUNTDOWN_SECONDS
        countdownProgress = 1f
        canSwitch = false
        locked = false
        state = RoundCameraState.IDLE
    }

    private fun notice(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    companion object {
        internal const val MIN_MS = 500L
        internal const val MAX_MS = 60_000L
        internal const val COUNTDOWN_SECONDS = 3
        internal const val COUNTDOWN_STEP_MS = 700L
        internal const val PREVIEW_WARMUP_FALLBACK_MS = 900L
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
        when (state) {
            RoundCameraState.PREVIEW -> {
                delay(RoundCameraController.PREVIEW_WARMUP_FALLBACK_MS)
                controller.onPreviewWarmupTimeout()
                delay(9_000L)
                controller.timeout()
            }
            RoundCameraState.COUNTDOWN -> {
                val totalSteps = RoundCameraController.COUNTDOWN_SECONDS * 20
                val totalMs = RoundCameraController.COUNTDOWN_SECONDS * RoundCameraController.COUNTDOWN_STEP_MS
                val stepMs = totalMs / totalSteps
                for (i in 0 until totalSteps) {
                    val fractionLeft = 1f - (i.toFloat() / totalSteps)
                    val remainingSec = ((fractionLeft * RoundCameraController.COUNTDOWN_SECONDS) + 0.99f)
                        .toInt()
                        .coerceIn(1, RoundCameraController.COUNTDOWN_SECONDS)
                    controller.updateCountdown(remainingSec, fractionLeft)
                    delay(stepMs)
                }
                controller.updateCountdown(0, 0f)
                controller.startRecordingNow()
            }
            RoundCameraState.STARTING, RoundCameraState.FINALIZING -> {
                delay(10_000L)
                controller.timeout()
            }
            else -> Unit
        }
    }

    val recordProgress by animateFloatAsState(
        targetValue = (controller.seconds / 60f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 350, easing = LinearEasing),
        label = "round_rec_progress"
    )
    var dragAccum by remember(state) { mutableStateOf(Offset.Zero) }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.80f))
            .semantics { paneTitle = "Запись видеокружка" }
    ) {
        // Consume touches behind the recorder and support swipe left (cancel) / swipe up (lock).
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(controller) {
                    detectDragGestures(
                        onDragStart = { dragAccum = Offset.Zero },
                        onDragEnd = { dragAccum = Offset.Zero },
                        onDragCancel = { dragAccum = Offset.Zero },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            dragAccum += dragAmount
                            if (dragAccum.x < -88.dp.toPx()) {
                                dragAccum = Offset.Zero
                                controller.cancel()
                            } else if (!controller.locked && dragAccum.y < -72.dp.toPx()) {
                                dragAccum = Offset.Zero
                                controller.lock()
                            }
                        }
                    )
                }
        )

        Column(
            Modifier
                .align(Alignment.Center)
                .safeDrawingPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top status chip
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF1F2430).copy(alpha = 0.90f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val dotColor = when (state) {
                        RoundCameraState.RECORDING -> Color(0xFFEF4444)
                        RoundCameraState.COUNTDOWN -> Color(0xFF38BDF8)
                        else -> Color(0xFF94A3B8)
                    }
                    Box(
                        Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = when (state) {
                            RoundCameraState.PREVIEW -> "Подготовка камеры…"
                            RoundCameraState.COUNTDOWN -> "Начало через ${controller.countdownRemaining}…"
                            RoundCameraState.STARTING -> "Запускаем запись…"
                            RoundCameraState.FINALIZING -> "Сохраняем запись…"
                            else -> String.format(
                                Locale.ROOT,
                                "%02d:%02d / 01:00",
                                controller.seconds / 60,
                                controller.seconds % 60
                            )
                        },
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("video_note_timer_label")
                    )
                }
            }

            // Live Circular Viewfinder with Countdown / Recording Progress Arc
            Box(
                Modifier
                    .widthIn(max = 288.dp)
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF23293A), Color(0xFF0E121A))
                        )
                    )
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

                // Outer ring arc (countdown drains in cyan, recording fills in crisp white/blue)
                Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
                    val strokeWidth = 4.dp.toPx()
                    val inset = strokeWidth / 2f
                    val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                    val topLeft = Offset(inset, inset)
                    drawArc(
                        color = Color.White.copy(alpha = 0.22f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth)
                    )
                    when (state) {
                        RoundCameraState.COUNTDOWN -> {
                            drawArc(
                                color = Color(0xFF38BDF8),
                                startAngle = -90f,
                                sweepAngle = 360f * controller.countdownProgress,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                            )
                        }
                        RoundCameraState.RECORDING -> {
                            drawArc(
                                color = Color.White,
                                startAngle = -90f,
                                sweepAngle = (360f * recordProgress).coerceAtLeast(4f),
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                            )
                        }
                        else -> Unit
                    }
                }

                // Animated Countdown Digit Overlay
                if (state == RoundCameraState.COUNTDOWN && controller.countdownRemaining > 0) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.42f))
                            .testTag("video_note_countdown_badge"),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = controller.countdownRemaining,
                            transitionSpec = {
                                (scaleIn(initialScale = 1.4f, animationSpec = tween(220)) + fadeIn(tween(150))) togetherWith
                                    (scaleOut(targetScale = 0.65f, animationSpec = tween(180)) + fadeOut(tween(120)))
                            },
                            label = "countdown_digit"
                        ) { count ->
                            Text(
                                text = count.toString(),
                                color = Color.White,
                                fontSize = 48.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if ((state == RoundCameraState.PREVIEW && !controller.isPreviewStreaming) ||
                    state == RoundCameraState.STARTING ||
                    state == RoundCameraState.FINALIZING
                ) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
                }
            }

            // Secondary camera controls
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(
                    onClick = controller::switchCamera,
                    enabled = controller.canSwitch && (
                        state == RoundCameraState.RECORDING ||
                            state == RoundCameraState.COUNTDOWN ||
                            state == RoundCameraState.PREVIEW
                        ),
                    modifier = Modifier.testTag("video_note_switch_camera")
                ) { Icon(Icons.Filled.Cameraswitch, "Переключить камеру") }
                if (controller.hasFlash) {
                    FilledTonalIconButton(
                        onClick = controller::toggleTorch,
                        enabled = state == RoundCameraState.RECORDING ||
                            state == RoundCameraState.COUNTDOWN ||
                            state == RoundCameraState.PREVIEW,
                        modifier = Modifier.testTag("video_note_flash")
                    ) {
                        Icon(
                            if (controller.torchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                            if (controller.torchEnabled) "Выключить подсветку" else "Включить подсветку"
                        )
                    }
                }
                if (state == RoundCameraState.COUNTDOWN) {
                    FilledTonalButton(
                        onClick = controller::startRecordingNow,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("video_note_skip_countdown")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Начать")
                    }
                }
            }

            if (!controller.locked && state != RoundCameraState.FINALIZING) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (state == RoundCameraState.RECORDING) "Отпустите для отправки" else "Превью перед записью",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "← отмена   ↑ запись без удержания",
                        color = Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // Primary bottom action controls
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(
                    onClick = controller::cancel,
                    modifier = Modifier.testTag("video_note_cancel")
                ) {
                    Icon(Icons.Filled.Close, "Отменить запись")
                }
                if (!controller.locked && state != RoundCameraState.FINALIZING) {
                    FilledTonalIconButton(
                        onClick = controller::lock,
                        modifier = Modifier.testTag("video_note_lock")
                    ) {
                        Icon(Icons.Filled.Lock, "Запись без удержания")
                    }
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
