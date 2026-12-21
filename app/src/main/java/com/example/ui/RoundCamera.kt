package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

@Composable
internal fun rememberRoundCamera(chatId: String, uid: String?, send: (Uri, String) -> Unit): () -> Unit {
    val context = LocalContext.current
    var pending by rememberSaveable(chatId, uid) { mutableStateOf<String?>(null) }
    fun notice(message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { success ->
        val file = pending?.let { File(it) }
        pending = null
        if (success && file != null && file.length() > 0 && uid != null) {
            send(Uri.fromFile(file), uid)
        } else {
            file?.delete()
            if (success) notice("Камера не сохранила запись")
        }
    }
    fun start() {
        try {
            val file = File.createTempFile("round_", ".mp4", context.cacheDir)
            pending = file.path
            camera.launch(FileProvider.getUriForFile(context, context.packageName + ".provider", file))
        } catch (_: Exception) {
            pending?.let { File(it).delete() }
            pending = null
            notice("Не удалось открыть камеру")
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) start() else notice("Для записи разрешите доступ к камере")
    }
    return {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) start()
        else permission.launch(Manifest.permission.CAMERA)
    }
}
