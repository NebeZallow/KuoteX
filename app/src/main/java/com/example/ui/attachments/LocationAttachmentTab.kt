package com.example.ui.attachments

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale
import kotlin.math.*

enum class OsmMapLayer(val label: String) {
    MAP("Карта"),
    SATELLITE("Спутник"),
    HYBRID("Гибрид")
}

data class LocationAttachmentPayload(
    val latitude: Double,
    val longitude: Double,
    val address: String,
    val mapLayer: OsmMapLayer = OsmMapLayer.MAP,
    val isLive: Boolean = false,
    val liveDurationMinutes: Int = 0,
    val liveExpiresAt: Long? = null
) {
    fun toDocumentJson(): String = JSONObject().apply {
        put("type", if (isLive) "telegram_live_location" else "telegram_location")
        put("latitude", latitude)
        put("longitude", longitude)
        put("address", address)
        put("mapLayer", mapLayer.name)
        put("isLive", isLive)
        put("liveDurationMinutes", liveDurationMinutes)
        if (liveExpiresAt != null) put("liveExpiresAt", liveExpiresAt)
    }.toString()

    companion object {
        fun fromDocumentJson(raw: String?): LocationAttachmentPayload? {
            if (raw.isNullOrBlank()) return null
            if (!raw.contains("\"type\":\"telegram_location\"") &&
                !raw.contains("\"type\":\"telegram_live_location\"")
            ) return null
            return try {
                val json = JSONObject(raw)
                val type = json.optString("type")
                if (type != "telegram_location" && type != "telegram_live_location") return null
                val layer = runCatching {
                    OsmMapLayer.valueOf(json.optString("mapLayer", OsmMapLayer.MAP.name))
                }.getOrDefault(OsmMapLayer.MAP)
                LocationAttachmentPayload(
                    latitude = json.optDouble("latitude", 55.7558),
                    longitude = json.optDouble("longitude", 37.6173),
                    address = json.optString("address", ""),
                    mapLayer = layer,
                    isLive = json.optBoolean("isLive", type == "telegram_live_location"),
                    liveDurationMinutes = json.optInt("liveDurationMinutes", 0),
                    liveExpiresAt = if (json.has("liveExpiresAt") && !json.isNull("liveExpiresAt")) json.optLong("liveExpiresAt") else null
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

@Composable
fun LocationAttachmentTab(
    onSendLocation: (LocationAttachmentPayload) -> Unit,
    modifier: Modifier = Modifier,
    sheetState: AttachmentSheetUiState? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasLocationPermission by remember {
        mutableStateOf(DeviceLocationRepository.hasLocationPermission(context))
    }
    var userLat by remember { mutableDoubleStateOf(55.7558) }
    var userLon by remember { mutableDoubleStateOf(37.6173) }
    var hasRealGpsFix by remember { mutableStateOf(false) }

    var pinLat by remember { mutableDoubleStateOf(55.7558) }
    var pinLon by remember { mutableDoubleStateOf(37.6173) }
    var zoomLevel by remember { mutableIntStateOf(15) }
    var mapLayer by remember { mutableStateOf(OsmMapLayer.MAP) }
    var showLayersMenu by remember { mutableStateOf(false) }

    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }
    var isFetchingGps by remember { mutableStateOf(false) }
    var resolvedAddress by remember { mutableStateOf("Определение адреса...") }
    var showLiveDurationDialog by remember { mutableStateOf(false) }

    val expandProgress = sheetState?.expandProgress ?: 1f
    val headerProgress = ((expandProgress - 0.15f) / 0.65f).coerceIn(0f, 1f)
    val showFullscreenHeader = headerProgress >= 0.5f
    val topSafeInsetDp = sheetState?.topSafeInsetDp ?: 0.dp
    val bottomOverlayInsetDp = sheetState?.bottomCarouselInsetDp ?: 84.dp

    LaunchedEffect(showSearch, showFullscreenHeader) {
        if (showSearch && showFullscreenHeader) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    val refreshCurrentGps: () -> Unit = {
        scope.launch {
            isFetchingGps = true
            val coords = DeviceLocationRepository.fetchCurrentCoordinates(context)
            if (coords != null) {
                userLat = coords.first
                userLon = coords.second
                pinLat = coords.first
                pinLon = coords.second
                hasRealGpsFix = true
            }
            isFetchingGps = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = granted
        if (granted) {
            refreshCurrentGps()
        }
    }

    LaunchedEffect(hasLocationPermission) {
        if (hasLocationPermission && !hasRealGpsFix) {
            refreshCurrentGps()
        }
    }

    LaunchedEffect(pinLat, pinLon) {
        delay(320L)
        resolvedAddress = DeviceLocationRepository.reverseGeocode(context, pinLat, pinLon)
    }

    if (showLiveDurationDialog) {
        AlertDialog(
            onDismissRequest = { showLiveDurationDialog = false },
            containerColor = Color(0xFF1E1F26),
            title = {
                Text("Транслировать геопозицию", color = Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Выберите длительность трансляции вашей текущей геопозиции в чате:",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 14.sp
                    )
                    listOf(
                        15 to "15 минут",
                        60 to "1 час",
                        480 to "8 часов"
                    ).forEach { (mins, label) ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFF292B34),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showLiveDurationDialog = false
                                    onSendLocation(
                                        LocationAttachmentPayload(
                                            latitude = userLat,
                                            longitude = userLon,
                                            address = resolvedAddress,
                                            mapLayer = mapLayer,
                                            isLive = true,
                                            liveDurationMinutes = mins,
                                            liveExpiresAt = System.currentTimeMillis() + mins * 60_000L
                                        )
                                    )
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.ShareLocation, contentDescription = null, tint = Color(0xFF9E7BFF))
                                Spacer(Modifier.width(12.dp))
                                Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showLiveDurationDialog = false }) {
                    Text("Отмена", color = Color(0xFF9E7BFF))
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF141519))
            .then(sheetState?.contentNestedScrollModifier ?: Modifier)
            .testTag("location_attachment_tab")
    ) {
        // Interactive Map Viewport
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
        ) {
            InteractiveOsmMapViewport(
                centerLat = pinLat,
                centerLon = pinLon,
                userLat = userLat,
                userLon = userLon,
                showUserDot = hasRealGpsFix,
                zoom = zoomLevel,
                layer = mapLayer,
                onCenterChanged = { newLat, newLon ->
                    pinLat = newLat
                    pinLon = newLon
                },
                modifier = Modifier.fillMaxSize()
            )

            // Floating Top Controls: Partial vs Fullscreen Telegram Glass Header
            val topHeaderPadding = lerp(18.dp, topSafeInsetDp + 8.dp, headerProgress)
            val partialHeaderAlpha = (1f - headerProgress * 1.5f).coerceIn(0f, 1f)
            val fullscreenHeaderAlpha = ((headerProgress - 0.2f) / 0.8f).coerceIn(0f, 1f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topHeaderPadding, start = 12.dp, end = 12.dp, bottom = 10.dp)
                    .align(Alignment.TopCenter),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (fullscreenHeaderAlpha > 0.01f) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = fullscreenHeaderAlpha
                                    translationY = (1f - fullscreenHeaderAlpha) * -14f
                                },
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF1C1D24).copy(alpha = 0.92f),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.12f)),
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable {
                                    if (showSearch) {
                                        showSearch = false
                                        searchQuery = ""
                                    } else {
                                        sheetState?.onCollapseToPartial?.invoke()
                                    }
                                }
                                .testTag("location_fullscreen_back_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Назад",
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = Color(0xFF1C1D24).copy(alpha = 0.92f),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.12f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                if (showSearch) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                            if (searchQuery.isEmpty()) {
                                                Text("Поиск", color = Color.White.copy(alpha = 0.45f), fontSize = 15.sp)
                                            }
                                            BasicTextField(
                                                value = searchQuery,
                                                onValueChange = { searchQuery = it },
                                                singleLine = true,
                                                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                                                cursorBrush = SolidColor(Color(0xFF9E7BFF)),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .focusRequester(searchFocusRequester)
                                                    .testTag("location_fullscreen_search_input")
                                            )
                                        }
                                        if (searchQuery.isNotBlank()) {
                                            IconButton(
                                                onClick = {
                                                    scope.launch {
                                                        val found = DeviceLocationRepository.forwardGeocode(context, searchQuery)
                                                        if (found != null) {
                                                            pinLat = found.first
                                                            pinLon = found.second
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.ArrowForward,
                                                    contentDescription = "Найти",
                                                    tint = Color(0xFF9E7BFF),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "Геопозиция",
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF1C1D24).copy(alpha = 0.92f),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.12f)),
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable {
                                    if (showSearch && searchQuery.isNotBlank()) {
                                        scope.launch {
                                            val found = DeviceLocationRepository.forwardGeocode(context, searchQuery)
                                            if (found != null) {
                                                pinLat = found.first
                                                pinLon = found.second
                                            }
                                        }
                                    } else {
                                        showSearch = !showSearch
                                    }
                                }
                                .testTag("location_fullscreen_search_toggle")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Search,
                                    contentDescription = "Поиск места",
                                    tint = if (showSearch) Color(0xFF9E7BFF) else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Floating Layers switcher circle tucked on the right under search circle (matching Telegram)
                    Box(modifier = Modifier.align(Alignment.End)) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF1C1D24).copy(alpha = 0.92f),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.12f)),
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .clickable { showLayersMenu = true }
                                .testTag("location_layers_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Layers, contentDescription = "Слой карты", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }

                        DropdownMenu(
                            expanded = showLayersMenu,
                            onDismissRequest = { showLayersMenu = false },
                            containerColor = Color(0xFF23242C)
                        ) {
                            OsmMapLayer.entries.forEach { layer ->
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                layer.label,
                                                color = if (mapLayer == layer) Color(0xFF9E7BFF) else Color.White,
                                                fontWeight = if (mapLayer == layer) FontWeight.Bold else FontWeight.Normal
                                            )
                                            if (mapLayer == layer) {
                                                Spacer(Modifier.width(10.dp))
                                                Icon(Icons.Filled.Check, contentDescription = null, tint = Color(0xFF9E7BFF), modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    },
                                    onClick = {
                                        mapLayer = layer
                                        showLayersMenu = false
                                    }
                                )
                            }
                        }
                        }
                    }
                    }
                    if (partialHeaderAlpha > 0.01f) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = partialHeaderAlpha
                                    translationY = headerProgress * 12f
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = Color(0xFF1C1D24).copy(alpha = 0.92f),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.12f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Search,
                                    contentDescription = "Поиск адреса",
                                    tint = Color.White.copy(alpha = 0.65f),
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (searchQuery.isEmpty()) {
                                        Text("Поиск места или адреса", color = Color.White.copy(alpha = 0.5f), fontSize = 14.sp)
                                    }
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                        cursorBrush = SolidColor(Color(0xFF9E7BFF)),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (searchQuery.isNotBlank()) {
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                val found = DeviceLocationRepository.forwardGeocode(context, searchQuery)
                                                if (found != null) {
                                                    pinLat = found.first
                                                    pinLon = found.second
                                                }
                                            }
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Найти", tint = Color(0xFF9E7BFF), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF1C1D24).copy(alpha = 0.92f),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.12f)),
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { sheetState?.onExpandToFullscreen?.invoke() }
                                .testTag("location_expand_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.OpenInFull, contentDescription = "На весь экран", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        Box {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF1C1D24).copy(alpha = 0.92f),
                                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.12f)),
                                modifier = Modifier
                                    .size(44.dp)
                                    .clickable { showLayersMenu = true }
                                    .testTag("location_layers_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.Layers, contentDescription = "Слой карты", tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }

                            DropdownMenu(
                                expanded = showLayersMenu,
                                onDismissRequest = { showLayersMenu = false },
                                containerColor = Color(0xFF23242C)
                            ) {
                                OsmMapLayer.entries.forEach { layer ->
                                    DropdownMenuItem(
                                        text = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    layer.label,
                                                    color = if (mapLayer == layer) Color(0xFF9E7BFF) else Color.White,
                                                    fontWeight = if (mapLayer == layer) FontWeight.Bold else FontWeight.Normal
                                                )
                                                if (mapLayer == layer) {
                                                    Spacer(Modifier.width(10.dp))
                                                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color(0xFF9E7BFF), modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        },
                                        onClick = {
                                            mapLayer = layer
                                            showLayersMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                    }
                }

                AnimatedVisibility(visible = !hasLocationPermission) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF222431).copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, Color(0xFF9E7BFF).copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.LocationOn, contentDescription = null, tint = Color(0xFF9E7BFF))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "Разрешите доступ к GPS для определения точной геопозиции",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text("Включить", color = Color(0xFF9E7BFF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Zoom +/- & Recenter Purple FAB (Bottom Right over map)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF1C1D24).copy(alpha = 0.9f),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f))
                ) {
                    Column {
                        IconButton(
                            onClick = { zoomLevel = (zoomLevel + 1).coerceAtMost(18) },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Приблизить", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        HorizontalDivider(modifier = Modifier.width(26.dp), color = Color.White.copy(alpha = 0.1f))
                        IconButton(
                            onClick = { zoomLevel = (zoomLevel - 1).coerceAtLeast(10) },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Filled.Remove, contentDescription = "Отдалить", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                FloatingActionButton(
                    onClick = {
                        if (hasLocationPermission) {
                            refreshCurrentGps()
                        } else {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    containerColor = Color(0xFF9E7BFF),
                    contentColor = Color.White,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("location_recenter_fab")
                ) {
                    if (isFetchingGps) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.MyLocation, contentDescription = "Моя геопозиция")
                    }
                }
            }
        }

        // Action Card below map
        Surface(
            color = Color(0xFF191A20),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = bottomOverlayInsetDp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            onSendLocation(
                                LocationAttachmentPayload(
                                    latitude = pinLat,
                                    longitude = pinLon,
                                    address = resolvedAddress,
                                    mapLayer = mapLayer,
                                    isLive = false
                                )
                            )
                        }
                        .padding(vertical = 8.dp)
                        .testTag("send_selected_location_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF9E7BFF)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Place, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Отправить выбранную геопозицию",
                            color = Color.White,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = resolvedAddress,
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier.padding(vertical = 6.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            if (hasLocationPermission) {
                                showLiveDurationDialog = true
                            } else {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        }
                        .padding(vertical = 8.dp)
                        .testTag("share_live_location_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF28B5BA)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.ShareLocation, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Транслировать геопозицию",
                            color = Color.White,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = String.format(Locale.US, "Координаты: %.4f, %.4f", pinLat, pinLon),
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 12.5.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun InteractiveOsmMapViewport(
    centerLat: Double,
    centerLon: Double,
    userLat: Double,
    userLon: Double,
    showUserDot: Boolean,
    zoom: Int,
    layer: OsmMapLayer,
    onCenterChanged: ((Double, Double) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val tileSizePx = 256f

    // Compute continuous world tile coordinate of center
    val n = 2.0.pow(zoom)
    val worldCenterX = (centerLon + 180.0) / 360.0 * n
    val latRad = Math.toRadians(centerLat.coerceIn(-85.0, 85.0))
    val worldCenterY = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n

    val baseTileX = floor(worldCenterX).toInt()
    val baseTileY = floor(worldCenterY).toInt()
    val fracX = (worldCenterX - baseTileX).toFloat()
    val fracY = (worldCenterY - baseTileY).toFloat()

    Box(
        modifier = modifier
            .background(if (layer == OsmMapLayer.MAP) Color(0xFF1F2733) else Color(0xFF131A1D))
            .onSizeChanged { viewportSize = it }
            .then(
                if (onCenterChanged != null) {
                    Modifier
                        .pointerInput(zoom, centerLat, centerLon) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val pixelsPerTile = tileSizePx * 1.4f
                                val dTileX = -dragAmount.x / pixelsPerTile
                                val dTileY = -dragAmount.y / pixelsPerTile
                                val nextX = (worldCenterX + dTileX).coerceIn(0.0, n - 0.001)
                                val nextY = (worldCenterY + dTileY).coerceIn(0.0, n - 0.001)
                                val newLon = nextX / n * 360.0 - 180.0
                                val newLat = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * nextY / n))))
                                onCenterChanged(newLat, newLon)
                            }
                        }
                        .pointerInput(zoom, viewportSize) {
                            detectTapGestures { tap ->
                                if (viewportSize.width == 0 || viewportSize.height == 0) return@detectTapGestures
                                val pixelsPerTile = tileSizePx * 1.4f
                                val dxTiles = (tap.x - viewportSize.width / 2f) / pixelsPerTile
                                val dyTiles = (tap.y - viewportSize.height / 2f) / pixelsPerTile
                                val nextX = (worldCenterX + dxTiles).coerceIn(0.0, n - 0.001)
                                val nextY = (worldCenterY + dyTiles).coerceIn(0.0, n - 0.001)
                                val newLon = nextX / n * 360.0 - 180.0
                                val newLat = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * nextY / n))))
                                onCenterChanged(newLat, newLon)
                            }
                        }
                } else Modifier
            )
    ) {
        // Subtle fallback grid underneath tiles while network images resolve
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 36.dp.toPx()
            val lineColor = if (layer == OsmMapLayer.MAP) {
                Color.White.copy(alpha = 0.06f)
            } else {
                Color(0xFF4CA88B).copy(alpha = 0.09f)
            }
            var x = 0f
            while (x < size.width) {
                drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
            }
        }

        if (viewportSize.width > 0 && viewportSize.height > 0) {
            val displayTilePx = (tileSizePx * 1.4f).roundToInt()
            val halfW = viewportSize.width / 2f
            val halfH = viewportSize.height / 2f
            val maxTileIdx = n.toInt()

            for (dx in -1..1) {
                for (dy in -1..1) {
                    val tx = ((baseTileX + dx) % maxTileIdx + maxTileIdx) % maxTileIdx
                    val ty = (baseTileY + dy).coerceIn(0, maxTileIdx - 1)
                    val tileUrl = when (layer) {
                        OsmMapLayer.MAP -> "https://tile.openstreetmap.org/$zoom/$tx/$ty.png"
                        OsmMapLayer.SATELLITE, OsmMapLayer.HYBRID ->
                            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$zoom/$ty/$tx"
                    }
                    val offsetX = (halfW + (dx - fracX) * displayTilePx).roundToInt()
                    val offsetY = (halfH + (dy - fracY) * displayTilePx).roundToInt()

                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(tileUrl)
                            .addHeader("User-Agent", "KuoteXAndroid/1.0")
                            .crossfade(false)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .offset { IntOffset(offsetX, offsetY) }
                            .size(with(androidx.compose.ui.platform.LocalDensity.current) { displayTilePx.toDp() })
                    )

                    if (layer == OsmMapLayer.HYBRID) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data("https://tile.openstreetmap.org/$zoom/$tx/$ty.png")
                                .addHeader("User-Agent", "KuoteXAndroid/1.0")
                                .build(),
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            alpha = 0.34f,
                            modifier = Modifier
                                .offset { IntOffset(offsetX, offsetY) }
                                .size(with(androidx.compose.ui.platform.LocalDensity.current) { displayTilePx.toDp() })
                        )
                    }
                }
            }
        }

        // User GPS blue dot if visible in viewport
        if (showUserDot && viewportSize.width > 0) {
            val uWorldX = (userLon + 180.0) / 360.0 * n
            val uLatRad = Math.toRadians(userLat.coerceIn(-85.0, 85.0))
            val uWorldY = (1.0 - ln(tan(uLatRad) + 1.0 / cos(uLatRad)) / PI) / 2.0 * n
            val pixelsPerTile = tileSizePx * 1.4f
            val uPxX = viewportSize.width / 2f + ((uWorldX - worldCenterX) * pixelsPerTile).toFloat()
            val uPxY = viewportSize.height / 2f + ((uWorldY - worldCenterY) * pixelsPerTile).toFloat()
            Box(
                modifier = Modifier
                    .offset { IntOffset(uPxX.roundToInt() - 16, uPxY.roundToInt() - 16) }
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2196F3))
                    .padding(3.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }

        // Center Red Target Pin
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (-16).dp)
        ) {
            Icon(
                Icons.Filled.LocationOn,
                contentDescription = "Выбранная точка",
                tint = Color(0xFFFF3B5C),
                modifier = Modifier.size(40.dp)
            )
        }
    }
}
