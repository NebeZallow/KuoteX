package com.example.miniapp

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.ui.bot.TelegramVerifiedBadge
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors

@Composable
internal fun MiniAppLaunchOverlay(
    visible: Boolean,
    backgroundColor: Color,
    accentColor: Color,
    splashIconUri: String?,
    fallbackIconId: String?,
    fullscreenHeaderColor: Color?,
    fullscreenHeaderHeight: Dp
) = AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
    val fallbackIcon = rememberVectorPainter(
        when (fallbackIconId) {
            "rocket" -> Icons.Filled.RocketLaunch
            "bolt" -> Icons.Filled.Bolt
            "shop" -> Icons.Filled.ShoppingBag
            "game" -> Icons.Filled.SportsEsports
            "code" -> Icons.Filled.Code
            else -> Icons.Filled.AutoAwesome
        }
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
            .testTag("webapp_launch_screen")
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (fullscreenHeaderColor != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(fullscreenHeaderHeight)
                    .background(fullscreenHeaderColor)
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (splashIconUri == null) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = accentColor.copy(alpha = 0.16f),
                    modifier = Modifier.size(72.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(fallbackIcon, contentDescription = null, tint = accentColor, modifier = Modifier.size(36.dp))
                    }
                }
            } else {
                AsyncImage(
                    model = splashIconUri,
                    contentDescription = null,
                    placeholder = fallbackIcon,
                    error = fallbackIcon,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(84.dp)
                )
            }
            CircularProgressIndicator(
                color = accentColor.copy(alpha = 0.85f),
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
fun MiniAppHeaderBar(
    appTitle: String,
    appHandle: String,
    isInternal: Boolean,
    isFullscreen: Boolean,
    headerColor: Color,
    backButtonVisible: Boolean,
    settingsButtonVisible: Boolean,
    hasBotProfile: Boolean,
    onBackClick: () -> Unit,
    onCloseClick: () -> Unit,
    onMinimizeClick: () -> Unit = onCloseClick,
    onSettingsClick: () -> Unit,
    onOpenBotProfile: () -> Unit,
    onReload: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onAddToHomeScreen: () -> Unit,
    onCopyLink: () -> Unit,
    onShareGameScore: (() -> Unit)? = null,
    onOpenInBrowser: (() -> Unit)? = null
) {
    val contentColor = if (headerColor.luminance() < 0.5f) Color.White else Color(0xFF111827)
    var showMenu by remember { mutableStateOf(false) }

    Surface(
        color = headerColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    onClick = if (backButtonVisible) onBackClick else onCloseClick,
                    shape = CircleShape,
                    color = contentColor.copy(alpha = 0.08f),
                    modifier = Modifier
                        .size(34.dp)
                        .testTag(if (backButtonVisible) "webapp_back_button" else "webapp_close_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AnimatedContent(targetState = backButtonVisible, label = "miniapp_nav_icon") { showBack ->
                            Icon(
                                imageVector = if (showBack) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.Close,
                                contentDescription = if (showBack) "Назад" else "Закрыть Mini App",
                                tint = contentColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = appTitle,
                            color = contentColor,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isInternal) {
                            Spacer(Modifier.width(4.dp))
                            TelegramVerifiedBadge(size = 14.dp)
                        }
                    }
                    Text(
                        text = if (isInternal) "$appHandle • Mini App" else appHandle,
                        color = contentColor.copy(alpha = 0.65f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = contentColor.copy(alpha = 0.08f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (settingsButtonVisible) {
                            IconButton(
                                onClick = onSettingsClick,
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("webapp_settings_button")
                            ) {
                                Icon(
                                    Icons.Filled.Settings,
                                    contentDescription = "Настройки Mini App",
                                    tint = contentColor,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onMinimizeClick,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("webapp_minimize_button")
                        ) {
                            Icon(
                                Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Свернуть Mini App",
                                tint = contentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("webapp_more_button")
                        ) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = "Меню Mini App",
                                tint = contentColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    if (settingsButtonVisible) {
                        DropdownMenuItem(
                            text = { Text("Настройки") },
                            onClick = { showMenu = false; onSettingsClick() }
                        )
                    }
                    if (hasBotProfile) {
                        DropdownMenuItem(
                            text = { Text("Профиль бота") },
                            onClick = { showMenu = false; onOpenBotProfile() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Обновить") },
                        onClick = { showMenu = false; onReload() }
                    )
                    if (onOpenInBrowser != null) {
                        DropdownMenuItem(
                            text = { Text("Открыть в браузере") },
                            onClick = { showMenu = false; onOpenInBrowser() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(if (isFullscreen) "Выйти из полного экрана" else "На весь экран") },
                        onClick = { showMenu = false; onToggleFullscreen() }
                    )
                    DropdownMenuItem(
                        text = { Text("Добавить на главный экран") },
                        onClick = { showMenu = false; onAddToHomeScreen() }
                    )
                    DropdownMenuItem(
                        text = { Text("Копировать ссылку") },
                        onClick = { showMenu = false; onCopyLink() }
                    )
                    if (onShareGameScore != null) {
                        DropdownMenuItem(
                            text = { Text("Поделиться результатом") },
                            onClick = {
                                showMenu = false
                                onShareGameScore()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MiniAppBottomButtonsBar(
    mainButton: MiniAppBottomButtonState,
    secondaryButton: MiniAppBottomButtonState,
    bottomBarColor: Color,
    defaultPrimaryColor: Color,
    defaultSecondaryColor: Color,
    onMainClick: () -> Unit,
    onSecondaryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = mainButton.isVisible || secondaryButton.isVisible
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        Surface(
            color = bottomBarColor,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                when {
                    mainButton.isVisible && secondaryButton.isVisible -> {
                        when (secondaryButton.position.lowercase()) {
                            "top" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                NativeMiniAppButton(secondaryButton, defaultSecondaryColor, false, onSecondaryClick, Modifier.fillMaxWidth())
                                NativeMiniAppButton(mainButton, defaultPrimaryColor, true, onMainClick, Modifier.fillMaxWidth())
                            }
                            "bottom" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                NativeMiniAppButton(mainButton, defaultPrimaryColor, true, onMainClick, Modifier.fillMaxWidth())
                                NativeMiniAppButton(secondaryButton, defaultSecondaryColor, false, onSecondaryClick, Modifier.fillMaxWidth())
                            }
                            "right" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NativeMiniAppButton(mainButton, defaultPrimaryColor, true, onMainClick, Modifier.weight(1f))
                                NativeMiniAppButton(secondaryButton, defaultSecondaryColor, false, onSecondaryClick, Modifier.weight(1f))
                            }
                            else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NativeMiniAppButton(secondaryButton, defaultSecondaryColor, false, onSecondaryClick, Modifier.weight(1f))
                                NativeMiniAppButton(mainButton, defaultPrimaryColor, true, onMainClick, Modifier.weight(1f))
                            }
                        }
                    }
                    mainButton.isVisible -> {
                        NativeMiniAppButton(mainButton, defaultPrimaryColor, true, onMainClick, Modifier.fillMaxWidth())
                    }
                    secondaryButton.isVisible -> {
                        NativeMiniAppButton(secondaryButton, defaultSecondaryColor, false, onSecondaryClick, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun NativeMiniAppButton(
    state: MiniAppBottomButtonState,
    defaultBg: Color,
    isMain: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = state.colorHex?.let {
        runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull()
    } ?: defaultBg
    val fgColor = state.textColorHex?.let {
        runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull()
    } ?: if (bgColor.luminance() < 0.55f) Color.White else Color(0xFF111827)

    val shimmerX = if (state.hasShineEffect && state.isActive) {
        val transition = rememberInfiniteTransition(label = "miniapp_btn_shine")
        transition.animateFloat(
            initialValue = -0.3f,
            targetValue = 1.3f,
            animationSpec = infiniteRepeatable(
                animation = tween(1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shine_pos"
        ).value
    } else -1f

    Surface(
        onClick = { if (state.isActive && !state.isProgressVisible) onClick() },
        enabled = state.isActive,
        shape = RoundedCornerShape(12.dp),
        color = bgColor.copy(alpha = if (state.isActive) 1f else 0.55f),
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .testTag(if (isMain) "webapp_main_button" else "webapp_secondary_button")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (shimmerX >= -0.2f) {
                        Modifier.background(
                            Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    (shimmerX - 0.18f).coerceIn(0f, 1f) to Color.Transparent,
                                    shimmerX.coerceIn(0f, 1f) to Color.White.copy(alpha = 0.24f),
                                    (shimmerX + 0.18f).coerceIn(0f, 1f) to Color.Transparent
                                )
                            )
                        )
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 14.dp)
            ) {
                if (state.isProgressVisible) {
                    CircularProgressIndicator(
                        color = fgColor,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = state.text.ifBlank { if (isMain) "Continue" else "Cancel" },
                    color = fgColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun MiniAppPopupDialog(
    popup: MiniAppPopupRequest,
    onButtonClick: (String?) -> Unit
) {
    AlertDialog(
        onDismissRequest = { onButtonClick(null) },
        title = popup.title?.let { title -> { Text(title, fontWeight = FontWeight.SemiBold) } },
        text = { Text(popup.message) },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                popup.buttons.forEach { btn ->
                    val isDestructive = btn.type == "destructive"
                    TextButton(onClick = { onButtonClick(btn.id) }) {
                        Text(
                            text = btn.text,
                            color = if (isDestructive) Color(0xFFEF5350) else Color(0xFF3E88F7),
                            fontWeight = if (btn.type == "ok" || isDestructive) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    )
}

@Composable
fun MiniAppQrScannerDialog(
    request: MiniAppQrScanRequest,
    onQrResult: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var manualCode by remember { mutableStateOf("") }
    var lastDecoded by remember { mutableStateOf("") }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF18212D),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null, tint = Color(0xFF3E88F7))
                        Text("Сканер QR-кода", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Закрыть", tint = Color.White)
                    }
                }
                if (!request.text.isNullOrBlank()) {
                    Text(request.text, color = Color(0xFF9EB0C5), fontSize = 13.sp)
                }

                if (hasCameraPermission) {
                    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
                    DisposableEffect(Unit) {
                        onDispose { cameraExecutor.shutdown() }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black)
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val previewView = PreviewView(ctx)
                                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                                cameraProviderFuture.addListener({
                                    runCatching {
                                        val provider = cameraProviderFuture.get()
                                        val preview = Preview.Builder().build().apply {
                                            surfaceProvider = previewView.surfaceProvider
                                        }
                                        val reader = MultiFormatReader()
                                        val analysis = ImageAnalysis.Builder()
                                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                            .build().apply {
                                                setAnalyzer(cameraExecutor) { image ->
                                                    try {
                                                        runCatching {
                                                            val buffer = image.planes[0].buffer
                                                            val bytes = ByteArray(buffer.remaining())
                                                            buffer.get(bytes)
                                                            val source = PlanarYUVLuminanceSource(
                                                                bytes, image.width, image.height,
                                                                0, 0, image.width, image.height, false
                                                            )
                                                            val result = reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
                                                            val text = result.text
                                                            if (!text.isNullOrBlank() && text != lastDecoded) {
                                                                lastDecoded = text
                                                                onQrResult(text)
                                                            }
                                                        }
                                                    } finally {
                                                        image.close()
                                                    }
                                                }
                                            }
                                        provider.unbindAll()
                                        provider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            analysis
                                        )
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            }
                        )
                    }
                } else {
                    Text(
                        "Разрешение на камеру не выдано — можно ввести текст QR-кода вручную:",
                        color = Color(0xFF9EB0C5),
                        fontSize = 12.sp
                    )
                }

                OutlinedTextField(
                    value = manualCode,
                    onValueChange = { manualCode = it },
                    label = { Text("QR-код / строка") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (manualCode.isNotBlank()) onQrResult(manualCode.trim())
                    },
                    enabled = manualCode.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3E88F7))
                ) {
                    Text("Передать код в Mini App", color = Color.White)
                }
            }
        }
    }
}

@Composable
fun MiniAppSystemDialogs(
    controller: MiniAppRuntimeController,
    userPhone: String?,
    onForceClose: () -> Unit
) {
    controller.activePopup?.let { popup ->
        MiniAppPopupDialog(popup = popup, onButtonClick = controller::onPopupButtonClicked)
    }

    controller.activeQrScan?.let { qr ->
        MiniAppQrScannerDialog(
            request = qr,
            onQrResult = controller::onQrScanned,
            onDismiss = controller::onQrClosed
        )
    }

    controller.activePermissionPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = { controller.onPermissionResolved(prompt.type, false) },
            title = { Text(prompt.title, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(prompt.message)
                    prompt.summary?.takeIf { it.isNotBlank() }?.let { summary ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF1F2A36),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = summary,
                                color = Color(0xFF9EB0C5),
                                fontSize = 12.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { controller.onPermissionResolved(prompt.type, true, userPhone) }) {
                    Text("Разрешить", color = Color(0xFF3E88F7), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { controller.onPermissionResolved(prompt.type, false) }) {
                    Text("Отмена")
                }
            }
        )
    }

    controller.activeDownloadRequest?.let { req ->
        AlertDialog(
            onDismissRequest = { controller.onDownloadResolved(false) },
            title = { Text("Скачать файл?", fontWeight = FontWeight.SemiBold) },
            text = { Text("Mini App предлагает скачать файл «${req.fileName}».") },
            confirmButton = {
                TextButton(onClick = { controller.onDownloadResolved(true) }) {
                    Text("Скачать", color = Color(0xFF3E88F7), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { controller.onDownloadResolved(false) }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (controller.showCloseConfirmDialog) {
        AlertDialog(
            onDismissRequest = { controller.showCloseConfirmDialog = false },
            title = { Text("Закрыть Mini App?", fontWeight = FontWeight.SemiBold) },
            text = { Text("Внесённые вами данные внутри приложения могут не сохраниться.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        controller.showCloseConfirmDialog = false
                        onForceClose()
                    }
                ) {
                    Text("Закрыть", color = Color(0xFFEF5350), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { controller.showCloseConfirmDialog = false }) {
                    Text("Остаться")
                }
            }
        )
    }
}
