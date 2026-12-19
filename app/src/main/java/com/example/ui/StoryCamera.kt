package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Recording
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.camera.view.video.AudioConfig
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File

@Composable
internal fun ColumnScope.StoryCamera(
    onMedia: (Uri, Boolean) -> Unit,
    onGallery: () -> Unit,
    onText: () -> Unit,
    onCollage: () -> Unit,
    onLive: (() -> Unit)?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val executor = ContextCompat.getMainExecutor(context)
    fun granted(name: String) = ContextCompat.checkSelfPermission(context, name) == PackageManager.PERMISSION_GRANTED
    var camera by remember { mutableStateOf(granted(Manifest.permission.CAMERA)) }
    var mic by remember { mutableStateOf(granted(Manifest.permission.RECORD_AUDIO)) }
    val cameraRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { camera = it }
    val audioRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { mic = it }
    var mode by remember { mutableStateOf("Фото") }
    var controller by remember { mutableStateOf<LifecycleCameraController?>(null) }
    var streaming by remember { mutableStateOf(false) }
    val preview = remember(context) { PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
    } }
    DisposableEffect(preview, lifecycle) {
        val observer = androidx.lifecycle.Observer<PreviewView.StreamState> { streaming = it == PreviewView.StreamState.STREAMING }
        preview.previewStreamState.observe(lifecycle, observer)
        onDispose { preview.previewStreamState.removeObserver(observer) }
    }
    var front by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var capturing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var seconds by remember { mutableLongStateOf(0L) }
    val video = mode == "Видео"
    val busy = recording != null || capturing
    LaunchedEffect(Unit) { if (!camera) cameraRequest.launch(Manifest.permission.CAMERA) }
    DisposableEffect(lifecycle, camera, front, video) {
        var active: LifecycleCameraController? = null
        if (camera) {
            try {
                val next = LifecycleCameraController(context)
                active = next
                next.cameraSelector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                next.setEnabledUseCases(if (video) CameraController.VIDEO_CAPTURE else CameraController.IMAGE_CAPTURE)
                next.bindToLifecycle(lifecycle)
                controller = next
                error = null
            } catch (_: Exception) { error = "Камера недоступна. Выберите файл из галереи." }
        }
        onDispose {
            recording?.stop()
            streaming = false
            controller = null
            active?.unbind()
        }
    }
    fun capture() {
        val device = controller ?: return
        if (recording != null) { recording?.stop(); return }
        if (capturing) return
        try {
            val file = File.createTempFile("story_", if (video) ".mp4" else ".jpg", context.cacheDir)
            error = null
            if (video) {
                seconds = 0
                recording = device.startRecording(FileOutputOptions.Builder(file).build(), AudioConfig.create(mic), executor) { event ->
                    if (event is VideoRecordEvent.Status) seconds = event.recordingStats.recordedDurationNanos / 1_000_000_000
                    if (event is VideoRecordEvent.Finalize && controller === device) {
                        recording = null
                        if (event.hasError()) error = "Не удалось записать видео"
                        else onMedia(Uri.fromFile(file), true)
                    }
                }
            } else {
                capturing = true
                device.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), executor,
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                            capturing = false
                            if (controller === device) onMedia(Uri.fromFile(file), false)
                        }
                        override fun onError(exception: ImageCaptureException) {
                            capturing = false
                            error = "Не удалось сделать фото"
                        }
                    })
            }
        } catch (_: Exception) {
            capturing = false
            error = "Съёмка недоступна"
        }
    }
    Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF191C21))) {
        if (camera) {
            AndroidView(factory = { preview }, update = { it.controller = controller }, modifier = Modifier.fillMaxSize())
            if (!streaming && error == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        }
        else Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Button({ cameraRequest.launch(Manifest.permission.CAMERA) }) { Text("Разрешить доступ к камере") }
            TextButton(onGallery) { Text("Выбрать из галереи", color = Color.White) }
        }
        Box(Modifier.fillMaxSize().background(storyShade))
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            if (recording != null) Text("●  $seconds с", color = Color.White)
            else {
                if (video) IconButton({
                    if (granted(Manifest.permission.RECORD_AUDIO)) mic = !mic else audioRequest.launch(Manifest.permission.RECORD_AUDIO)
                }) { Icon(if (mic) Icons.Default.Mic else Icons.Default.MicOff, "Микрофон", tint = Color.White) }
                IconButton(onCollage, enabled = !busy) { Icon(Icons.Default.GridOn, "Коллаж из галереи", tint = Color.White) }
                IconButton(onText, enabled = !busy) { Icon(Icons.Default.TextFields, "Текстовая история", tint = Color.White) }
            }
        }
        error?.let { Text(it, Modifier.align(Alignment.Center).padding(20.dp), color = Color.White) }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(22.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onGallery, enabled = !busy) { Icon(Icons.Default.PhotoLibrary, "Галерея", tint = Color.White) }
            if (mode == "Трансляция" && onLive != null) Button(onLive, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE34662))) {
                Text("К трансляции")
            } else Box(Modifier.size(74.dp).border(3.dp, Color.White, CircleShape)
                .semantics {
                    contentDescription = if (recording != null) "Остановить запись" else if (video) "Записать видео" else "Сделать фото"
                }
                .clip(CircleShape).clickable(enabled = (streaming || recording != null) && !capturing) { capture() },
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(if (recording == null) 62.dp else 30.dp)
                    .background(if (video) Color(0xFFFF4858) else Color.White, if (recording == null) CircleShape else RoundedCornerShape(6.dp)))
            }
            IconButton({ front = !front }, enabled = !busy) { Icon(Icons.Default.Cameraswitch, "Сменить камеру", tint = Color.White) }
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center) {
        listOfNotNull(if (onLive != null) "Трансляция" else null, "Фото", "Видео").forEach { item ->
            Text(item, Modifier.clip(CircleShape).background(if (mode == item) Color(0xFF333338) else Color.Transparent)
                .clickable(enabled = !busy) {
                    mode = item
                    if (item == "Видео" && !mic) audioRequest.launch(Manifest.permission.RECORD_AUDIO)
                }.padding(horizontal = 15.dp, vertical = 9.dp), fontSize = 14.sp, color = Color.White)
        }
    }
}
