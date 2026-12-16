package com.example.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File

internal class VoiceRecorder(private val context: Context, private val request: () -> Unit) {
    private var recorder: MediaRecorder? = null
    private var output: File? = null

    @Suppress("DEPRECATION")
    fun begin(): Boolean {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            request()
            return false
        }
        cancel()
        return runCatching {
            val file = File.createTempFile("kx_voice_", ".m4a", context.cacheDir)
            output = file
            val mic = if (android.os.Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
            recorder = mic
            mic.setAudioSource(MediaRecorder.AudioSource.MIC)
            mic.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mic.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mic.setAudioSamplingRate(44100)
            mic.setAudioEncodingBitRate(64000)
            mic.setOutputFile(file.absolutePath)
            mic.prepare()
            mic.start()
            true
        }.getOrElse {
            cancel()
            Toast.makeText(context, "Микрофон недоступен", Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun finish(): File? {
        val file = output
        val ok = runCatching { checkNotNull(recorder).stop() }.isSuccess
        runCatching { recorder?.release() }
        recorder = null
        output = null
        if (ok && file != null && file.length() > 0) return file
        file?.delete()
        return null
    }

    fun cancel() {
        if (recorder != null || output != null) finish()?.delete()
    }
}

@Composable
internal fun rememberVoiceRecorder(chatId: String, onStop: () -> Unit): VoiceRecorder {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        Toast.makeText(context, if (allowed) "Удерживайте микрофон для записи" else "Нужен доступ к микрофону", Toast.LENGTH_SHORT).show()
    }
    val recorder = remember(context, chatId) { VoiceRecorder(context) { launcher.launch(Manifest.permission.RECORD_AUDIO) } }
    val cancel by rememberUpdatedState(onStop)
    DisposableEffect(owner, recorder) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) { recorder.cancel(); cancel() }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); recorder.cancel() }
    }
    return recorder
}
