package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Brush
import com.example.ui.botapi.BotRegistry
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import com.example.utils.ChatDateTimeFormatter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument

import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.ui.zIndex
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.shouldShowRationale
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.navigation.NavDestination
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.first
import com.example.data.folders.ChatFolder
import com.example.data.folders.matches
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import kotlinx.coroutines.delay
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import android.content.Intent
import android.widget.Toast

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import com.example.ui.channel.*

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.lazy.LazyRow
import org.koin.androidx.compose.koinViewModel
import com.example.ui.navigation.AuthNavGraph
import com.example.ui.navigation.MainAppNavGraph
import com.example.ui.navigation.AppDestinations
import com.example.data.authStateFlow
import com.example.data.DirectoryStatus
import com.google.firebase.auth.FirebaseAuth
import com.example.data.story.StoryRecord

val LocalActiveAccount = compositionLocalOf<UserAccount?> { null }

enum class SplashTransitionState {
    ACTIVE,
    TRANSITIONING,
    DISMISSED
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun MainAppNavigation(
    viewModel: AppViewModel = koinViewModel(),
    externalSplashState: SplashTransitionState? = null
) {
    var internalSplashState by remember { mutableStateOf(SplashTransitionState.ACTIVE) }
    val splashState = externalSplashState ?: internalSplashState

    val splashTransition = updateTransition(targetState = splashState, label = "TelegramSplashTransition")

    // Telegram-style entrance: Chat list scales from 0.94f to 1.0f and blooms into view
    val mainContentScale by splashTransition.animateFloat(
        transitionSpec = {
            tween(durationMillis = 460, easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f))
        },
        label = "mainContentScale"
    ) { state ->
        when (state) {
            SplashTransitionState.ACTIVE -> 0.94f
            SplashTransitionState.TRANSITIONING -> 1.0f
            SplashTransitionState.DISMISSED -> 1.0f
        }
    }

    val mainContentAlpha by splashTransition.animateFloat(
        transitionSpec = {
            tween(durationMillis = 380, easing = FastOutSlowInEasing)
        },
        label = "mainContentAlpha"
    ) { state ->
        when (state) {
            SplashTransitionState.ACTIVE -> 0.6f
            SplashTransitionState.TRANSITIONING -> 1.0f
            SplashTransitionState.DISMISSED -> 1.0f
        }
    }

    // Splash overlay exit: zooms smoothly and dissolves
    val splashAlpha by splashTransition.animateFloat(
        transitionSpec = {
            tween(durationMillis = 440, easing = FastOutSlowInEasing)
        },
        label = "splashAlpha"
    ) { state ->
        when (state) {
            SplashTransitionState.ACTIVE -> 1.0f
            SplashTransitionState.TRANSITIONING -> 0.0f
            SplashTransitionState.DISMISSED -> 0.0f
        }
    }

    val splashExitScale by splashTransition.animateFloat(
        transitionSpec = {
            tween(durationMillis = 460, easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f))
        },
        label = "splashExitScale"
    ) { state ->
        when (state) {
            SplashTransitionState.ACTIVE -> 1.0f
            SplashTransitionState.TRANSITIONING -> 1.24f
            SplashTransitionState.DISMISSED -> 1.24f
        }
    }

    LaunchedEffect(splashState, externalSplashState) {
        if (externalSplashState == null && splashState == SplashTransitionState.TRANSITIONING) {
            kotlinx.coroutines.delay(460)
            internalSplashState = SplashTransitionState.DISMISSED
        }
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val theme by viewModel.theme.collectAsState()
    val isBatterySaverSetting by viewModel.batterySaverEnabled.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current

    var showStorageAlert by remember { mutableStateOf(false) }
    var storageAlertMessage by remember { mutableStateOf("") }
    
    LaunchedEffect(Unit) {
        // Run asynchronously with a delay so it does not block or compete during initial frame rendering
        kotlinx.coroutines.delay(2000)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                fun getFolderSize(file: java.io.File, maxDepth: Int = 3, currentDepth: Int = 0): Long {
                    if (currentDepth > maxDepth || !file.exists()) return 0L
                    var size: Long = 0
                    if (file.isDirectory) {
                        file.listFiles()?.forEach {
                            size += getFolderSize(it, maxDepth, currentDepth + 1)
                        }
                    } else {
                        size = file.length()
                    }
                    return size
                }
                
                val dbParent = context.getDatabasePath("messenger_db").parentFile ?: context.filesDir
                val dbSize = getFolderSize(dbParent)
                val cacheSize = getFolderSize(context.cacheDir)
                val totalAppSize = dbSize + cacheSize
                
                val stat = android.os.StatFs(context.filesDir.path)
                val availableBytes = stat.availableBytes
                
                // If less than 500 MB remaining, alert the user
                if (availableBytes < 500L * 1024 * 1024 || totalAppSize > 1024L * 1024 * 1024) { 
                    storageAlertMessage = "Storage Warning: Device has ${availableBytes / (1024 * 1024)} MB free. App encrypted database and cache are currently using ${totalAppSize / (1024 * 1024)} MB. Please free up space."
                    showStorageAlert = true
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

        }
    }
    
    if (showStorageAlert) {
        AlertDialog(
            onDismissRequest = { showStorageAlert = false },
            title = { Text("Storage Limit Warning") },
            text = { Text(storageAlertMessage) },
            confirmButton = {
                TextButton(onClick = { showStorageAlert = false }) { Text("OK") }
            }
        )
    }
    var isCharging by remember { mutableStateOf(false) }
    var batteryLevel by remember { mutableFloatStateOf(100f) }
    var registeredBatteryReceiver by remember { mutableStateOf<android.content.BroadcastReceiver?>(null) }
    LaunchedEffect(context) {
        kotlinx.coroutines.delay(1200)
        val filter = android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: android.content.Context, intent: android.content.Intent) {
                val status: Int = intent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
                val chargingNow = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == android.os.BatteryManager.BATTERY_STATUS_FULL
                if (chargingNow != isCharging) {
                    isCharging = chargingNow
                }

                val level: Int = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
                val scale: Int = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)
                if (level != -1 && scale != -1) {
                    val pct = level * 100f / scale.toFloat()
                    if (pct != batteryLevel) {
                        batteryLevel = pct
                    }
                }
            }
        }
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
            registeredBatteryReceiver = receiver
        }
    }
    androidx.compose.runtime.DisposableEffect(context) {
        onDispose {
            registeredBatteryReceiver?.let { receiver ->
                runCatching { context.unregisterReceiver(receiver) }
            }
            registeredBatteryReceiver = null
        }
    }
    val isBatterySaver = isBatterySaverSetting && batteryLevel < 20f
    val opacity by viewModel.themeOpacity.collectAsState()
    val requires2FA by viewModel.requires2FA.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val isAddingAccount by viewModel.isAddingAccount.collectAsState()
    val switchingAccount by viewModel.switchingAccount.collectAsStateWithLifecycle()
    val switchNotice by viewModel.switchNotice.collectAsStateWithLifecycle()
    LaunchedEffect(switchNotice) {
        switchNotice?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.clearSwitchNotice()
        }
    }
    val activeAccount = accounts.find { it.isActive }
    val firebaseUser by remember { com.example.data.safeAuthStateFlow() }
        .collectAsStateWithLifecycle(initialValue = com.example.data.safeCurrentFirebaseUser())

    val currentFirebaseUser = firebaseUser?.takeUnless { it.isAnonymous }
    val session by viewModel.accountSession.collectAsStateWithLifecycle()
    val blockedAccount by viewModel.blockedAccount.collectAsStateWithLifecycle()
    LaunchedEffect(currentFirebaseUser?.uid) {
        viewModel.ensureAccountForFirebaseUser(currentFirebaseUser, context)
    }

    val isAuthComplete = currentFirebaseUser != null && activeAccount?.id == currentFirebaseUser.uid &&
        session == com.example.auth.AccountSession.State.Ready(currentFirebaseUser.uid) &&
        requires2FA == null && !isAddingAccount
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showCreateChannelDialog by remember { mutableStateOf(false) }
    var showCreateSecretChatDialog by remember { mutableStateOf(false) }
    var isStoryExpanded by remember { mutableStateOf(true) }
    var isSearchCollapsed by remember { mutableStateOf(false) }
    var requestSearchFocus by remember { mutableStateOf(false) }
    var isThemeBgPaused by remember { mutableStateOf(false) }

    val shouldPauseThemeBg = isThemeBgPaused || !isAuthComplete || splashState == SplashTransitionState.ACTIVE

    Box(modifier = Modifier.fillMaxSize()) {
        // Main App Screen (Chat list, navigation, drawer)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = mainContentScale
                    scaleY = mainContentScale
                    alpha = mainContentAlpha
                }
        ) {
            CompositionLocalProvider(LocalActiveAccount provides activeAccount) {
                Box(modifier = Modifier.fillMaxSize()) {
            // Render Active Theme Canvas in background (paused whenever offscreen/in chat)
            androidx.compose.animation.Crossfade(
                targetState = theme,
                animationSpec = tween(420),
                label = "ThemeTransition"
            ) { targetTheme ->
                when (targetTheme) {
                    AppTheme.NEON_SNOWFLAKES -> NeonSnowflakesBackground(isStatic = shouldPauseThemeBg, isBatterySaver = isBatterySaver, opacity = 1f)
                    AppTheme.NEON_CHERRY_BLOSSOM -> NeonCherryBlossomBackground(isStatic = shouldPauseThemeBg, isBatterySaver = isBatterySaver, opacity = 1f)
                    AppTheme.NEON_CONFETTI -> NeonConfettiBackground(isStatic = shouldPauseThemeBg, isBatterySaver = isBatterySaver, opacity = 1f)
                    AppTheme.NEON_MOON -> NeonMoonBackground(isStatic = shouldPauseThemeBg, opacity = 1f)
                    AppTheme.NEON_ROOM_FOG -> NeonRoomFogBackground(isStatic = shouldPauseThemeBg, opacity = 1f)
                    AppTheme.DEFAULT -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                }
            }
            // ParticleOverlay(theme)


            if (!isAuthComplete || currentFirebaseUser == null) {
                AuthNavGraph(
                    accounts = accounts,
                    requires2FA = requires2FA,
                    isAddingAccount = isAddingAccount,
                    appViewModel = viewModel,
                    onAuthSuccess = { accountId ->
                        if (com.example.data.safeCurrentFirebaseUser()?.uid == accountId) {
                            viewModel.clearAddingAccount()
                        }
                    }
                )
                // Keep the sign-in coroutine alive until the matching profile is committed.
                if (currentFirebaseUser != null && requires2FA == null && !isAddingAccount &&
                    session !is com.example.auth.AccountSession.State.Failed) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
                if (blockedAccount != null) {
                    TelegramModerationBlockedDialog(blockedAccount!!, viewModel::dismissBlockedAccount)
                } else if (currentFirebaseUser != null &&
                    session == com.example.auth.AccountSession.State.Failed(currentFirebaseUser.uid)) {
                    AlertDialog(
                        onDismissRequest = {},
                        title = { Text("Не удалось открыть профиль") },
                        text = { Text("Вход выполнен. Повторите загрузку профиля KuoteX или выберите другой аккаунт.") },
                        confirmButton = {
                            TextButton(onClick = {
                                viewModel.ensureAccountForFirebaseUser(currentFirebaseUser, context, retry = true)
                            }) { Text("Повторить") }
                        },
                        dismissButton = {
                            TextButton(onClick = { viewModel.logout(context) }) { Text("Выйти") }
                        }
                    )
                }
            } else {
                key(currentFirebaseUser.uid) {
                val activeUid = currentFirebaseUser.uid
                val callManager: com.example.webrtc.CallManager = org.koin.compose.koinInject()
                val activeCallState by callManager.activeCallState.collectAsStateWithLifecycle()
                val incomingCallDoc by callManager.incomingCall.collectAsStateWithLifecycle()

                androidx.compose.runtime.DisposableEffect(activeUid) {
                    callManager.startListeningForIncomingCalls(activeUid)
                    onDispose {
                        callManager.stopListeningForIncomingCalls()
                    }
                }

                val mainNavController = rememberNavController()
                val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
                androidx.compose.runtime.DisposableEffect(mainNavController) {
                    val listener = androidx.navigation.NavController.OnDestinationChangedListener { _, destination, args ->
                            viewModel.setActiveChat(if (destination.route == AppDestinations.CHAT) args?.getString("chatId") else null)
                        focusManager.clearFocus()
                    }
                    mainNavController.addOnDestinationChangedListener(listener)
                    onDispose {
                        mainNavController.removeOnDestinationChangedListener(listener)
                            viewModel.setActiveChat(null)
                    }
                }
                val currentBackStackEntry by mainNavController.currentBackStackEntryAsState()
                val currentRoute = currentBackStackEntry?.destination?.route?.substringBefore("/")
                val fullRoute = currentBackStackEntry?.destination?.route
                val activeMiniAppSession by viewModel.activeMiniAppSession.collectAsStateWithLifecycle()
                val showSections = isMainSection(fullRoute) && activeMiniAppSession == null &&
                    WindowInsets.ime.getBottom(LocalDensity.current) == 0

                LaunchedEffect(currentRoute) {
                    if (currentRoute != null && currentRoute != AppDestinations.CHAT_LIST) {
                        isThemeBgPaused = true
                    } else {
                        // Let the pop/slide transition finish smoothly before resuming heavy particle canvases
                        kotlinx.coroutines.delay(300L)
                        isThemeBgPaused = false
                    }
                }

                // Firebase Analytics: Track Screen Transitions
                LaunchedEffect(fullRoute) {
                    if (!fullRoute.isNullOrEmpty()) {
                        com.example.analytics.AnalyticsTracker.logScreenView(
                            screenName = fullRoute,
                            screenClass = fullRoute.substringBefore("?").substringBefore("/{"),
                            params = mapOf("route" to fullRoute)
                        )
                    }
                }

                val drawerWidthPx = with(LocalDensity.current) { 300.dp.toPx() }
                val shouldComposeDrawer by remember(drawerWidthPx) {
                    derivedStateOf {
                        drawerState.currentValue != DrawerValue.Closed ||
                            drawerState.targetValue != DrawerValue.Closed ||
                            drawerState.isAnimationRunning ||
                            (!drawerState.currentOffset.isNaN() && drawerState.currentOffset > -(drawerWidthPx - 2f))
                    }
                }

                ModalNavigationDrawer(
                    drawerState = drawerState,
                    gesturesEnabled = currentRoute == AppDestinations.CHAT_LIST || currentRoute == null,
                    drawerContent = {
                        ModalDrawerSheet(
                            modifier = Modifier.width(300.dp),
                            drawerContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                        ) {
                            if (shouldComposeDrawer) {
                                AccountDrawerContent(
                                    viewModel = viewModel,
                                    onCloseDrawer = { scope.launch { drawerState.close() } },
                                    navController = mainNavController,
                                    onCreateGroupClick = { showCreateGroupDialog = true },
                                    onCreateChannelClick = { showCreateChannelDialog = true },
                                    onCreateSecretChatClick = { showCreateSecretChatDialog = true }
                                )
                            } else {
                                Spacer(modifier = Modifier.fillMaxSize())
                            }
                        }
                    }
                ) {
            if (showCreateSecretChatDialog) {
                com.example.ui.secret.SecretChatPicker(viewModel, mainNavController) {
                    showCreateSecretChatDialog = false
                }
            }
            if (showCreateGroupDialog) {
                CreateChatDialog(
                    isGroup = true,
                    onDismiss = { showCreateGroupDialog = false },
                    onCreate = { name, desc, photo, isPrivate, linkOrUsername ->
                        viewModel.createChat(name, desc, photo, isPrivate, linkOrUsername, true, false)
                    }
                )
            }
            if (showCreateChannelDialog) {
                CreateChatDialog(
                    isGroup = false,
                    onDismiss = { showCreateChannelDialog = false },
                    onCreate = { name, desc, photo, isPrivate, linkOrUsername ->
                        viewModel.createChat(name, desc, photo, isPrivate, linkOrUsername, false, true)
                    }
                )
            }
                    Column(Modifier.fillMaxSize()) {
                        MainAppNavGraph(
                            navController = mainNavController,
                            modifier = Modifier.fillMaxWidth().weight(1f).then(
                                if (showSections) Modifier.consumeWindowInsets(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                                else Modifier
                            ),
                            viewModel = viewModel,
                            isStoryExpanded = isStoryExpanded,
                            onStoryExpandedChange = { isStoryExpanded = it },
                            isSearchCollapsed = isSearchCollapsed,
                            onSearchCollapsedChange = { isSearchCollapsed = it },
                            storiesProgress = 0f,
                            onStoriesProgressChange = {},
                            requestSearchFocus = requestSearchFocus,
                            onSearchFocusHandled = { requestSearchFocus = false },
                            onOpenDrawer = { scope.launch { drawerState.open() } },
                            onCreateGroupClick = { showCreateGroupDialog = true },
                            onCreateChannelClick = { showCreateChannelDialog = true }
                        )
                        val navInbox by viewModel.chats.collectAsStateWithLifecycle()
                        val navUnread = remember(navInbox) {
                            navInbox.sumOf { if (it.isArchived || it.isBlocked || it.isMuted) 0 else it.unreadCount }
                        }
                        val navPhoto = activeAccount?.let {
                            rememberAccountPhotos(it.id, it.profilePicUrl, thumbnail = true).firstOrNull()
                        }
                        var lastSectionRoute by remember { mutableStateOf(AppDestinations.CHAT_LIST) }
                        if (fullRoute != null && isMainSection(fullRoute)) {
                            lastSectionRoute = fullRoute
                        }
                        AnimatedVisibility(
                            visible = showSections && fullRoute != null,
                            enter = expandVertically(
                                expandFrom = Alignment.Bottom,
                                animationSpec = tween(220, easing = FastOutSlowInEasing)
                            ) + fadeIn(tween(180)),
                            exit = shrinkVertically(
                                shrinkTowards = Alignment.Bottom,
                                animationSpec = tween(180, easing = FastOutSlowInEasing)
                            ) + fadeOut(tween(140))
                        ) {
                            KuoteXNavigation(lastSectionRoute, navUnread, navPhoto) { target ->
                                mainNavController.navigateToTopLevel(target)
                            }
                        }
                    }
                }

                // Floating PiP Live Stream Player (renders over chats & other screens with spring physics transition)
                val pipStreamSession by viewModel.pipStreamSession.collectAsStateWithLifecycle()
                val isPipMuted by viewModel.isPipMuted.collectAsStateWithLifecycle()

                StorySubscriptionSync(viewModel)
                StoryNotificationTarget(viewModel, mainNavController)

                // Pending navigation from persistent notification click
                val pendingStreamHostId by viewModel.pendingOpenStreamHostId.collectAsStateWithLifecycle()
                LaunchedEffect(pendingStreamHostId) {
                    pendingStreamHostId?.let { hostId ->
                        viewModel.setPendingOpenStreamHostId(null)
                        mainNavController.navigate("broadcast/$hostId")
                    }
                }

                val pendingOpenChatId by viewModel.pendingOpenChatId.collectAsStateWithLifecycle()
                LaunchedEffect(pendingOpenChatId) {
                    pendingOpenChatId?.let { chatId ->
                        viewModel.setPendingOpenChatId(null)
                        mainNavController.navigateSafe("chat/$chatId")
                    }
                }

                val showPip = pipStreamSession != null && currentRoute != "broadcast"
                AnimatedVisibility(
                    visible = showPip,
                    enter = fadeIn(
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                    ) + scaleIn(
                        initialScale = 0.4f,
                        transformOrigin = TransformOrigin(0.9f, 0.85f),
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) + slideInVertically(
                        initialOffsetY = { it / 3 },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ),
                    exit = fadeOut(
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                    ) + scaleOut(
                        targetScale = 0.4f,
                        transformOrigin = TransformOrigin(0.9f, 0.85f),
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    ) + slideOutVertically(
                        targetOffsetY = { it / 3 },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                ) {
                    pipStreamSession?.let { session ->
                        com.example.ui.components.FloatingPipStreamPlayer(
                            session = session,
                            isMuted = isPipMuted,
                            onToggleMute = { viewModel.togglePipMute() },
                            onSwitchToBackgroundAudio = {
                                viewModel.switchToBackgroundAudio(context)
                                android.widget.Toast.makeText(context, "Фоновое аудио активно. Уведомление создано.", android.widget.Toast.LENGTH_SHORT).show()
                            },
                            onExpand = {
                                val hostId = session.hostUserId
                                viewModel.closePipMode()
                                mainNavController.navigate("broadcast/$hostId")
                            },
                            onClose = {
                                viewModel.closePipMode()
                            }
                        )
                    }
                }

                // In-App Background Audio Bar (when listening to stream audio in background without video window)
                val bgAudioSession by viewModel.backgroundAudioSession.collectAsStateWithLifecycle()
                val isBgAudioPlaying by viewModel.isBackgroundAudioPlaying.collectAsStateWithLifecycle()
                val isBgAudioMuted by viewModel.isBackgroundAudioMuted.collectAsStateWithLifecycle()

                val showBgAudio = bgAudioSession != null && isBgAudioPlaying && pipStreamSession == null && currentRoute != "broadcast"
                AnimatedVisibility(
                    visible = showBgAudio,
                    enter = slideInVertically(
                        initialOffsetY = { -it },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) + fadeIn(
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                    ) + scaleIn(
                        initialScale = 0.85f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ),
                    exit = slideOutVertically(
                        targetOffsetY = { -it },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    ) + fadeOut(
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                    ) + scaleOut(
                        targetScale = 0.85f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    ),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 48.dp, start = 16.dp, end = 16.dp)
                        .zIndex(90f)
                ) {
                    bgAudioSession?.let { audioSession ->
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = Color(0xFF10141E).copy(alpha = 0.95f),
                            border = BorderStroke(1.dp, Brush.horizontalGradient(listOf(Color(0xFFE040FB), Color(0xFF00E5FF)))),
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val hostId = audioSession.hostUserId
                                    mainNavController.navigate("broadcast/$hostId")
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Pulsing audio icon
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .background(Color(0xFFE040FB).copy(alpha = 0.2f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.Headphones,
                                        contentDescription = "Фоновое аудио",
                                        tint = Color(0xFFE040FB),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = audioSession.title,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "${audioSession.hostDisplayName} • Фоновый эфир",
                                        color = Color(0xFF00E5FF),
                                        fontSize = 10.sp,
                                        maxLines = 1
                                    )
                                }

                                // Mute Toggle Button
                                IconButton(
                                    onClick = { viewModel.toggleBackgroundAudioMute(context) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        if (isBgAudioMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                                        contentDescription = "Mute Toggle",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                // Resume PiP Video Window Button
                                IconButton(
                                    onClick = {
                                        viewModel.stopBackgroundAudio(context)
                                        viewModel.enterPipMode(audioSession)
                                    },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.PictureInPictureAlt,
                                        contentDescription = "Open PiP",
                                        tint = Color(0xFF00E5FF),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                // Close / Stop Audio Button
                                IconButton(
                                    onClick = { viewModel.stopBackgroundAudio(context) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Stop Audio",
                                        tint = Color.White.copy(alpha = 0.7f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Telegram-style Floating Bubble Notification Overlay
                com.example.ui.components.TelegramBubbleNotificationOverlay(
                    onNavigateToChat = { chatId ->
                        mainNavController.navigateSafe("chat/$chatId")
                    }
                )

                // Incoming P2P WebRTC Call Floating Banner
                com.example.ui.call.IncomingCallOverlayBanner(
                    incomingCall = incomingCallDoc,
                    onAccept = { doc -> callManager.acceptIncomingCall(doc) },
                    onDecline = { doc -> callManager.declineIncomingCall(doc.id) },
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                // Draggable Floating Call Overlay when minimized
                AnimatedVisibility(
                    visible = activeCallState != null && activeCallState?.displayMode == com.example.webrtc.CallDisplayMode.FLOATING_OVERLAY,
                    enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                        scaleIn(initialScale = 0.6f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)),
                    exit = fadeOut(animationSpec = tween(180)) +
                        scaleOut(targetScale = 0.6f, animationSpec = tween(180))
                ) {
                    activeCallState?.let { floatingState ->
                        com.example.ui.call.FloatingCallOverlay(
                            callState = floatingState,
                            callManager = callManager,
                            onExpand = { callManager.expandToFullscreen() },
                            onEndCall = { callManager.endCurrentCall() }
                        )
                    }
                }

                // Draggable Floating Video PiP Overlay + PiP-expanded fullscreen player
                val activeVideoPip by com.example.ui.components.VideoPipController.session.collectAsStateWithLifecycle()
                com.example.ui.components.FloatingVideoPipOverlay(
                    modifier = Modifier.zIndex(68f)
                )
                activeVideoPip?.takeIf { it.isExpandedFromPip }?.let { expandedPip ->
                    com.example.ui.components.LightboxImageViewerDialog(
                        items = expandedPip.allItems,
                        initialIndex = expandedPip.itemIndex,
                        chatTitle = expandedPip.chatTitle,
                        chats = expandedPip.chats,
                        savedMessagesChatId = expandedPip.savedMessagesChatId,
                        channelShareLink = expandedPip.channelShareLink,
                        initialVideoPositionMs = expandedPip.positionMs,
                        onDismiss = {
                            com.example.ui.components.VideoPipController.close()
                        },
                        onReply = { item ->
                            com.example.ui.components.VideoPipController.close()
                            expandedPip.onReply?.invoke(item)
                        },
                        onShowInChat = { item ->
                            com.example.ui.components.VideoPipController.close()
                            expandedPip.onShowInChat?.invoke(item)
                        },
                        onDelete = { item ->
                            com.example.ui.components.VideoPipController.close()
                            expandedPip.onDelete?.invoke(item)
                        },
                        onForwardItems = expandedPip.onForwardItems
                    )
                }

                // Persistent Mini App Overlay (kept alive when minimized downward)
                activeMiniAppSession?.let { miniApp ->
                    val clipboardManager = LocalClipboardManager.current
                    key(miniApp.sessionKey) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(65f)
                        ) {
                            WebAppScreen(
                                url = miniApp.url,
                                initData = "bot_id=${miniApp.botId}",
                                botId = miniApp.botId,
                                activeAccount = activeAccount,
                                chatId = miniApp.sourceChatId ?: miniApp.botId,
                                directLinkId = miniApp.directLinkId,
                                isMinimized = miniApp.isMinimized,
                                onMinimize = { viewModel.minimizeMiniApp() },
                                onSendData = { payload ->
                                    if (miniApp.botId.isNotBlank()) {
                                        viewModel.sendMessage(miniApp.botId, activeAccount?.id ?: "", payload, null, null)
                                    }
                                },
                                onOpenBotProfile = {
                                    if (miniApp.botId.isNotBlank()) {
                                        viewModel.minimizeMiniApp()
                                        mainNavController.navigate(AppDestinations.profile(miniApp.botId)) {
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                onOpenTelegramLink = { rawLink ->
                                    val normalized = rawLink.trim()
                                    val sourceChatId = miniApp.sourceChatId ?: miniApp.botId
                                    com.example.data.BotGameLink.parse(normalized, allowRelative = true)?.let { game ->
                                        viewModel.minimizeMiniApp()
                                        mainNavController.navigate(
                                            AppDestinations.botGame(game.botUsername, game.gameShortName, sourceChatId)
                                        ) { launchSingleTop = true }
                                        return@WebAppScreen
                                    }
                                    val link = com.example.data.MiniAppLink.parse(normalized, allowRelative = true)
                                    val targetBot = link?.let { com.example.ui.botapi.BotRegistry.getBot(it.botUsername) }
                                    if (link != null && targetBot != null) {
                                        val target = (targetBot as? com.example.ui.botapi.CustomBot)?.let { link.resolve(it) }
                                        if (target != null) {
                                            viewModel.openMiniApp(targetBot.id, target.url, target.directLinkId, sourceChatId)
                                            return@WebAppScreen
                                        }
                                        viewModel.addBot(Chat(id = targetBot.id, title = targetBot.name, isBot = true, lastMessage = ""))
                                        viewModel.minimizeMiniApp()
                                        mainNavController.navigate(AppDestinations.chat(targetBot.id)) { launchSingleTop = true }
                                    } else {
                                        val resolvedUri = if (normalized.startsWith("http://") || normalized.startsWith("https://")) {
                                            normalized
                                        } else {
                                            "https://t.me/${normalized.trimStart('/')}"
                                        }
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, android.net.Uri.parse(resolvedUri))
                                            )
                                        }
                                    }
                                },
                                onSwitchInlineQuery = { query ->
                                    val inlineDraft = if (miniApp.botId.isNotBlank()) {
                                        "@${miniApp.botId.removePrefix("@")} $query".trim()
                                    } else {
                                        query
                                    }
                                    if (inlineDraft.isNotBlank()) {
                                        clipboardManager.setText(AnnotatedString(inlineDraft))
                                        Toast.makeText(context, "Inline-запрос скопирован: $inlineDraft", Toast.LENGTH_SHORT).show()
                                    }
                                    viewModel.minimizeMiniApp()
                                },
                                onClose = { viewModel.closeMiniApp() }
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = activeMiniAppSession?.isMinimized == true && currentRoute != "chat",
                    enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(180)),
                    exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(140)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(66f)
                ) {
                    activeMiniAppSession?.let { miniApp ->
                        com.example.ui.bot.BotFatherMiniAppDockBar(
                            title = miniApp.title ?: "Mini App",
                            subtitle = miniApp.subtitle,
                            includeNavigationBarsPadding = true,
                            onExpand = { viewModel.expandMiniApp() },
                            onClose = { viewModel.closeMiniApp() }
                        )
                    }
                }

                // Fullscreen WebRTC Call Overlay
                AnimatedVisibility(
                    visible = activeCallState != null && activeCallState?.displayMode == com.example.webrtc.CallDisplayMode.FULLSCREEN,
                    enter = slideInVertically(
                        initialOffsetY = { it / 6 },
                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                    ) + fadeIn(animationSpec = tween(220)),
                    exit = slideOutVertically(
                        targetOffsetY = { it / 6 },
                        animationSpec = tween(200)
                    ) + fadeOut(animationSpec = tween(180))
                ) {
                    activeCallState?.let { fullscreenState ->
                        ActiveCallFullscreenOverlay(
                            callState = fullscreenState,
                            callManager = callManager
                        )
                    }
                }
            }
                }
        }
    }
    }

    if (switchingAccount) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = {},
            properties = androidx.compose.ui.window.DialogProperties(
                dismissOnBackPress = false, dismissOnClickOutside = false
            )
        ) {
            Surface(shape = CircleShape) {
                CircularProgressIndicator(Modifier.padding(18.dp).size(34.dp))
            }
        }
    }

    // Seamless Telegram-style Splash Overlay (Iceberg + KuoteX Logo)
    if (externalSplashState == null && splashState != SplashTransitionState.DISMISSED) {
        SplashScreen(
            splashAlpha = splashAlpha,
            exitScale = splashExitScale,
            onAnimationReadyToTransition = {
                if (internalSplashState == SplashTransitionState.ACTIVE) {
                    internalSplashState = SplashTransitionState.TRANSITIONING
                }
            },
            onTransitionComplete = {
                internalSplashState = SplashTransitionState.DISMISSED
            }
        )
    }
}
}


@Composable
fun TwoFactorAuthScreen(
    onVerify: (String) -> Unit,
    onCancel: () -> Unit
) {
    var code by remember { mutableStateOf("") }
    
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha=0.9f)),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.padding(32.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Filled.Lock, contentDescription = "2FA", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(16.dp))
                Text("Two-Factor Authentication", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text("Enter the 6-digit code from your authenticator app.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                
                OutlinedTextField(
                    value = code,
                    onValueChange = { if (it.length <= 6) code = it },
                    placeholder = { Text("000000") },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(textAlign = androidx.compose.ui.text.style.TextAlign.Center, letterSpacing = 8.sp, fontSize = 24.sp)
                )
                
                Spacer(Modifier.height(24.dp))
                
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(onClick = onCancel) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { onVerify(code) },
                        enabled = code.length == 6
                    ) {
                        Text("Verify")
                    }
                }
            }
        }
    }
}

data class FolderTagInfo(
    val name: String,
    val color: Color
)

sealed interface ChatTabItem {
    val key: String
    val title: String
    val emoji: String? get() = null
    val colorHex: String? get() = null

    data object All : ChatTabItem {
        override val key = "all"
        override val title = "Все"
    }
    data object Personal : ChatTabItem {
        override val key = "personal"
        override val title = "Личные"
    }
    data object Groups : ChatTabItem {
        override val key = "groups"
        override val title = "Группы"
    }
    data object Channels : ChatTabItem {
        override val key = "channels"
        override val title = "Каналы"
    }
    data object Bots : ChatTabItem {
        override val key = "bots"
        override val title = "Боты"
    }
    data class Custom(val folder: ChatFolder) : ChatTabItem {
        override val key = folder.id
        override val title = folder.name
        override val emoji = folder.emoji
        override val colorHex = folder.colorHex
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun ChatListScreen(
    viewModel: AppViewModel, 
    navController: NavController, 
    isStoryExpanded: Boolean, 
    onStoryExpandedChange: (Boolean) -> Unit,
    isSearchCollapsed: Boolean = false,
    onSearchCollapsedChange: (Boolean) -> Unit = {},
    storiesProgress: Float = 0f,
    onStoriesProgressChange: (Float) -> Unit = {},
    requestSearchFocus: Boolean = false,
    onSearchFocusHandled: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onCreateGroupClick: () -> Unit = {},
    onCreateChannelClick: () -> Unit = {}
) {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    val chats by viewModel.chatList.collectAsStateWithLifecycle()
    val secrets by viewModel.secretInbox.collectAsStateWithLifecycle()
    val secretPeers = remember(secrets) { secrets.sessions.associate { it.id to it.peer } }
    var showSecretPicker by remember { mutableStateOf(false) }
    if (showSecretPicker) com.example.ui.secret.SecretChatPicker(viewModel, navController) {
        showSecretPicker = false
    }
    val drafts by viewModel.drafts.collectAsStateWithLifecycle()
    val typingChats by viewModel.typingChats.collectAsState()
    val customFolders by viewModel.chatFolders.collectAsStateWithLifecycle()
    val chatTagsEnabled by viewModel.chatTagsEnabled.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val activeAccount = LocalActiveAccount.current
    val currentUserId = activeAccount?.id ?: "1"
    val profileAudioPlayer = com.example.ui.audio.rememberChatAudioPlayerController(
        chatId = "chat_list_profile"
    )
    var showProfilePlaylistSheet by remember { mutableStateOf(false) }
    LaunchedEffect(currentUserId) {
        com.example.ui.audio.ProfilePlaylistStore.ensureLoaded(context, currentUserId)
    }

    val persistedStories by viewModel.storyFeed.collectAsStateWithLifecycle()
    val storySettings = rememberStorySettings(viewModel)
    val displayPersistedStories = remember(persistedStories, storySettings) {
        persistedStories.filterNot { it.authorKey() in storySettings.hidden ||
            it.oneView && it.owner != currentUserId && it.id in storySettings.viewed }
            .map { story -> if (story.id in storySettings.viewed) story.copy(isViewed = true) else story }
    }
    var selectedPersistedStory by remember(currentUserId) { mutableStateOf<StoryRecord?>(null) }
    var showPersistedStoryComposer by remember(currentUserId) { mutableStateOf(false) }

    var tabSearchQueries by rememberSaveable(currentUserId) { mutableStateOf(mapOf<String, String>()) }

    val tabs: List<ChatTabItem> = remember(customFolders) {
        listOf(
            ChatTabItem.All,
            ChatTabItem.Personal,
            ChatTabItem.Groups,
            ChatTabItem.Channels,
            ChatTabItem.Bots
        ) + customFolders.map { ChatTabItem.Custom(it) }
    }

    val vipPrefs = com.example.ui.vip.rememberVipPreferences()
    val firstTab = vipPrefs?.get("tab", "all") ?: "all"
    val pagerState = rememberPagerState(initialPage = tabs.indexOfFirst { it.key == firstTab }.coerceAtLeast(0)) { tabs.size }
    // Persist scroll positions by folder identity, even when tabs are reordered.
    val tabListStates = tabs.map { tab ->
        key(tab.key) { androidx.compose.foundation.lazy.rememberLazyListState() }
    }
    if (vipPrefs != null && vipPrefs.enabled("archive")) {
        LaunchedEffect(chats, currentUserId) {
            val since = vipPrefs.get("archiveSince").toLongOrNull() ?: return@LaunchedEffect
            chats.filter { it.id.startsWith("direct_") && !it.isContact && !it.isArchived && !it.isBlocked &&
                it.lastMessageTimestamp >= since && it.unreadCount > 0 && !vipPrefs.enabled("archiveChecked.${it.id}")
            }.forEach { chat ->
                vipPrefs.save("archiveChecked.${chat.id}", true)
                if (viewModel.getMessages(chat.id).first().all { it.senderId != currentUserId }) {
                    viewModel.toggleArchive(chat.id, false)
                }
            }
        }
    }

    var showDeleteFolderDialog by remember { mutableStateOf<ChatFolder?>(null) }
    var showShareFolderDialog by remember { mutableStateOf<ChatFolder?>(null) }
    var activeMenuTab by remember { mutableStateOf<ChatTabItem?>(null) }
    var pressingTabIndex by remember { mutableStateOf<Int?>(null) }
    var pressHoldProgress by remember { mutableFloatStateOf(0f) }
    var selectedChatForAction by remember { mutableStateOf<Chat?>(null) }

    val safeTabIndex = pagerState.currentPage.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val currentTab = tabs.getOrElse(safeTabIndex) { ChatTabItem.All }
    val currentQuery = tabSearchQueries[currentTab.key] ?: ""

    val density = LocalDensity.current
    val storiesHeightDp = 92.dp
    val searchBarHeightDp = 66.dp
    val maxHeaderHeightDp = storiesHeightDp + searchBarHeightDp

    val maxHeaderHeightPx = with(density) { maxHeaderHeightDp.toPx() }
    val storiesHeightPx = with(density) { storiesHeightDp.toPx() }
    val searchHeightPx = with(density) { searchBarHeightDp.toPx() }

    // Start with stories hidden (-storiesHeightPx) unless expanded
    val headerOffsetPxState = remember {
        mutableFloatStateOf(if (isStoryExpanded) 0f else -storiesHeightPx)
    }
    val headerOffsetAnimatable = remember {
        Animatable(headerOffsetPxState.floatValue)
    }
    val animJob = remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    // Telegram-style spring specification: fluid, bouncy yet responsive
    val springSpec = remember {
        spring<Float>(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        )
    }

    fun animateHeaderTo(target: Float, onDone: (() -> Unit)? = null) {
        animJob.value?.cancel()
        animJob.value = coroutineScope.launch {
            headerOffsetAnimatable.snapTo(headerOffsetPxState.floatValue)
            headerOffsetAnimatable.animateTo(target, springSpec) {
                headerOffsetPxState.floatValue = value
            }
            onDone?.invoke()
        }
    }

    // Coarse boolean flags derived only when thresholds cross (zero recomposition per drag frame)
    val isStoriesLayerMounted by remember(storiesHeightPx) {
        derivedStateOf {
            ((headerOffsetPxState.floatValue + storiesHeightPx) / storiesHeightPx) > 0.01f
        }
    }
    val isSearchLayerMounted by remember(maxHeaderHeightPx, searchHeightPx) {
        derivedStateOf {
            ((headerOffsetPxState.floatValue + maxHeaderHeightPx) / searchHeightPx) > 0.01f
        }
    }
    val isSearchCollapsedDerived by remember(maxHeaderHeightPx, searchHeightPx) {
        derivedStateOf {
            ((headerOffsetPxState.floatValue + maxHeaderHeightPx) / searchHeightPx) < 0.2f
        }
    }
    val showCompactHeaderAvatars by remember(storiesHeightPx) {
        derivedStateOf {
            ((headerOffsetPxState.floatValue + storiesHeightPx) / storiesHeightPx) < 0.99f
        }
    }

    // Automatic opening of stories and streams panel when reaching top edge of chat list
    val currentListState = tabListStates[safeTabIndex]
    LaunchedEffect(currentListState) {
        var prevIndex = currentListState.firstVisibleItemIndex
        var prevOffset = currentListState.firstVisibleItemScrollOffset

        snapshotFlow {
            Triple(
                currentListState.firstVisibleItemIndex,
                currentListState.firstVisibleItemScrollOffset,
                currentListState.isScrollInProgress
            )
        }.collect { (index, offset, _) ->
            val wasScrolledDown = prevIndex > 0 || prevOffset > 15
            val isAtStart = index == 0 && offset == 0
            val isScrollingUp = index < prevIndex || (index == prevIndex && offset < prevOffset)

            // When scrolling up and reaching the very start of the chat list:
            if (isAtStart && wasScrolledDown && isScrollingUp) {
                if (headerOffsetPxState.floatValue < 0f && animJob.value?.isActive != true) {
                    animateHeaderTo(0f) { onStoryExpandedChange(true) }
                }
            }

            prevIndex = index
            prevOffset = offset
        }
    }

    // Telegram "Pull-to-Reveal" Stories Panel Mechanics with sequential unfolding:
    // Updates headerOffsetPxState synchronously without launching per-frame coroutines.
    val searchAction = remember(currentUserId, safeTabIndex) { HeaderSearchVisibility() }
    val nestedScrollConnection = remember(maxHeaderHeightPx, storiesHeightPx, safeTabIndex, tabListStates, searchAction) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                val currentOffset = headerOffsetPxState.floatValue

                if (source == NestedScrollSource.UserInput) {
                    searchAction.onScroll(delta, with(density) { 10.dp.toPx() })
                }
                // Cancel running animation on user drag
                if (source == NestedScrollSource.UserInput && animJob.value?.isActive == true) {
                    animJob.value?.cancel()
                }

                // 1. If stories panel is open, collapse stories first!
                if (delta < 0f && currentOffset > -storiesHeightPx) {
                    val newOffset = (currentOffset + delta).coerceIn(-storiesHeightPx, 0f)
                    val consumedY = newOffset - currentOffset
                    headerOffsetPxState.floatValue = newOffset
                    return Offset(0f, consumedY)
                }

                // 2. If chat list is scrolled past top items, collapse search bar
                if (delta < 0f && currentOffset > -maxHeaderHeightPx && currentOffset <= -storiesHeightPx) {
                    val currentList = tabListStates[safeTabIndex]
                    val isScrolledPastTop = currentList.firstVisibleItemIndex > 0
                    if (isScrolledPastTop) {
                        val newOffset = (currentOffset + delta).coerceIn(-maxHeaderHeightPx, -storiesHeightPx)
                        val consumedY = newOffset - currentOffset
                        headerOffsetPxState.floatValue = newOffset
                        return Offset(0f, consumedY)
                    }
                }

                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                val currentOffset = headerOffsetPxState.floatValue

                if (source == NestedScrollSource.UserInput && animJob.value?.isActive == true) {
                    animJob.value?.cancel()
                }

                val currentList = tabListStates[safeTabIndex]
                val isAtVeryTop = currentList.firstVisibleItemIndex == 0 &&
                        currentList.firstVisibleItemScrollOffset == 0

                // 1. If search bar is collapsed, reveal search bar first
                if (delta > 0f && currentOffset < -storiesHeightPx) {
                    val newOffset = (currentOffset + delta).coerceIn(-maxHeaderHeightPx, -storiesHeightPx)
                    val consumedY = newOffset - currentOffset
                    headerOffsetPxState.floatValue = newOffset
                    return Offset(0f, consumedY)
                }

                // 2. When at the absolute beginning of the chat list, pull down reveals stories panel
                if (delta > 0f && isAtVeryTop && currentOffset < 0f) {
                    val progress = ((currentOffset + storiesHeightPx) / storiesHeightPx).coerceIn(0f, 1f)
                    val resistance = 0.85f - (0.35f * progress)
                    val newOffset = (currentOffset + delta * resistance).coerceIn(-storiesHeightPx, 0f)
                    val consumedY = (newOffset - currentOffset) / resistance
                    headerOffsetPxState.floatValue = newOffset
                    return Offset(0f, consumedY)
                }

                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val currentOffset = headerOffsetPxState.floatValue
                val currentList = tabListStates[safeTabIndex]
                val isAtVeryTop = currentList.firstVisibleItemIndex == 0 &&
                        currentList.firstVisibleItemScrollOffset == 0

                if (currentOffset > -storiesHeightPx && currentOffset < 0f) {
                    if (available.y < -120f) {
                        animateHeaderTo(-storiesHeightPx) { onStoryExpandedChange(false) }
                        return available
                    } else if (available.y > 120f && isAtVeryTop) {
                        animateHeaderTo(0f) { onStoryExpandedChange(true) }
                        return available
                    } else {
                        val threshold = -storiesHeightPx * 0.70f
                        val shouldOpen = currentOffset > threshold && isAtVeryTop
                        val target = if (shouldOpen) 0f else -storiesHeightPx
                        animateHeaderTo(target) { onStoryExpandedChange(shouldOpen) }
                    }
                } else if (currentOffset < -storiesHeightPx && currentOffset > -maxHeaderHeightPx) {
                    val target = if (currentOffset > -maxHeaderHeightPx + searchHeightPx * 0.5f) -storiesHeightPx else -maxHeaderHeightPx
                    animateHeaderTo(target)
                }
                return super.onPreFling(available)
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (available.y > 100f) {
                    val currentList = tabListStates[safeTabIndex]
                    val isAtVeryTop = currentList.firstVisibleItemIndex == 0 &&
                            currentList.firstVisibleItemScrollOffset == 0
                    if (isAtVeryTop && headerOffsetPxState.floatValue < 0f) {
                        animateHeaderTo(0f) { onStoryExpandedChange(true) }
                    }
                }
                return super.onPostFling(consumed, available)
            }
        }
    }

    LaunchedEffect(isSearchCollapsedDerived) {
        onSearchCollapsedChange(isSearchCollapsedDerived)
    }

    LaunchedEffect(isStoryExpanded) {
        val target = if (isStoryExpanded) 0f else -storiesHeightPx
        if (headerOffsetPxState.floatValue != target && animJob.value?.isActive != true) {
            animateHeaderTo(target)
        }
    }

    LaunchedEffect(currentQuery) {
        if (currentQuery.isNotBlank()) {
            animateHeaderTo(-storiesHeightPx)
        }
    }

    var openSearch by remember { mutableStateOf(false) }
    LaunchedEffect(requestSearchFocus, openSearch) {
        if (requestSearchFocus || openSearch) {
            try {
                tabListStates[safeTabIndex].scrollToItem(0)
                animateHeaderTo(-storiesHeightPx) { onStoryExpandedChange(false) }
                kotlinx.coroutines.withTimeoutOrNull(1500L) {
                    snapshotFlow { isSearchLayerMounted }.first { it }
                    androidx.compose.runtime.withFrameNanos { }
                    if (isSearchLayerMounted) {
                        searchFocusRequester.requestFocus()
                        keyboardController?.show()
                    }
                }
            } finally {
                openSearch = false
                if (requestSearchFocus) onSearchFocusHandled()
            }
        }
    }

    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val connectionStatus by viewModel.connectionStatus.collectAsStateWithLifecycle()
    val totalQueuedCount by viewModel.totalQueuedMessagesCount.collectAsStateWithLifecycle()
    val isSyncingQueue by viewModel.isSyncingQueue.collectAsStateWithLifecycle()
    val activeStreams by viewModel.activeStreams.collectAsStateWithLifecycle()
    val headerStories = remember(displayPersistedStories, activeStreams, currentUserId) {
        val live = activeStreams.values.filter { it.isLive && it.hostUserId != currentUserId }
            .map { Story(it.hostUserId, it.hostDisplayName, it.hostAvatarUrl, "", isLive = true) }
        val authors = storyGroups(displayPersistedStories).filter { it.first().owner != currentUserId }.map { group ->
            val story = group.last()
            Story(story.owner, story.ownerName, story.ownerAvatar, "", group.all { it.isViewed })
        }
        (live + authors).distinctBy { it.id }
    }

    val currentTheme by viewModel.theme.collectAsStateWithLifecycle()
    val inboxSurface = if (currentTheme == AppTheme.DEFAULT) MaterialTheme.colorScheme.surface else Color.Transparent
    Scaffold(
        containerColor = inboxSurface,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Start
                    ) {
                        if (showCompactHeaderAvatars) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.graphicsLayer {
                                    val storiesFrac = ((headerOffsetPxState.floatValue + storiesHeightPx) / storiesHeightPx).coerceIn(0f, 1f)
                                    val s = (1f - storiesFrac).coerceIn(0f, 1f)
                                    val a = (1f - storiesFrac * 1.5f).coerceIn(0f, 1f)
                                    scaleX = s
                                    scaleY = s
                                    alpha = a
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                            ) {
                                CompactStoryAvatarGroup(
                                    stories = headerStories,
                                    onClick = {
                                        onStoryExpandedChange(!isStoryExpanded)
                                    }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                        }

                        AnimatedContent(
                            targetState = connectionStatus,
                            transitionSpec = {
                                fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(180))
                            },
                            label = "connectionStatusAnim"
                        ) { status ->
                            when (status) {
                                ConnectionStatus.OFFLINE -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                                        )
                                        Text(
                                            text = if (totalQueuedCount > 0) "Ожидание сети ($totalQueuedCount)..." else "Ожидание сети...",
                                            fontWeight = FontWeight.SemiBold,
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                ConnectionStatus.CONNECTING -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = if (totalQueuedCount > 0) "Синхронизация ($totalQueuedCount)..." else "Подключение...",
                                            fontWeight = FontWeight.SemiBold,
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                ConnectionStatus.ONLINE -> {
                                    if (isSyncingQueue && totalQueuedCount > 0) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = "Отправка очереди ($totalQueuedCount)...",
                                                fontWeight = FontWeight.SemiBold,
                                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "KuoteX",
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            style = MaterialTheme.typography.titleLarge,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Filled.Menu, contentDescription = "Меню")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                containerColor = inboxSurface,
                scrolledContainerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                actions = {
                    HeaderSearchAction(visible = searchAction.visible) { openSearch = true }

                    IconButton(
                        onClick = {
                            navController.navigateSafe("settings/security")
                        }
                    ) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = "Код-пароль",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        )
                    }

                    var showTopMenu by remember { mutableStateOf(false) }
                    IconButton(onClick = { showTopMenu = true }) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = "Опции",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        )
                    }
                    DropdownMenu(
                        expanded = showTopMenu,
                        onDismissRequest = { showTopMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Создать группу") },
                            onClick = {
                                showTopMenu = false
                                onCreateGroupClick()
                            },
                            leadingIcon = { Icon(Icons.Filled.Group, contentDescription = null) }
                        )
                        DropdownMenuItem(
                            text = { Text("Создать канал") },
                            onClick = {
                                showTopMenu = false
                                onCreateChannelClick()
                            },
                            leadingIcon = { Icon(Icons.Filled.Campaign, contentDescription = null) }
                        )
                        DropdownMenuItem(
                            text = { Text("Новый секретный чат") },
                            onClick = {
                                showTopMenu = false
                                showSecretPicker = true
                            },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) }
                        )
                        DropdownMenuItem(
                            text = { Text("Плейлист профиля") },
                            onClick = {
                                showTopMenu = false
                                showProfilePlaylistSheet = true
                            },
                            leadingIcon = { Icon(Icons.Filled.LibraryMusic, contentDescription = null) },
                            modifier = Modifier.testTag("menu_profile_playlist")
                        )
                        DropdownMenuItem(
                            text = { Text("Папки с чатами") },
                            onClick = {
                                showTopMenu = false
                                navController.navigateSafe(AppDestinations.SETTINGS_FOLDERS)
                            },
                            leadingIcon = { Icon(Icons.Filled.Folder, contentDescription = null) }
                        )
                        DropdownMenuItem(
                            text = { Text("Настройки") },
                            onClick = {
                                showTopMenu = false
                                navController.navigateSafe("settings")
                            },
                            leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) }
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { navController.navigateSafe("contacts") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = CircleShape
            ) {
                Icon(Icons.Filled.Edit, "Новый чат")
            }
        }
    ) { scaffoldPadding ->
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(scaffoldPadding)
            .consumeWindowInsets(scaffoldPadding)
            .imePadding()
            .nestedScroll(nestedScrollConnection)
    ) {
        // Stage 3 element: Stories Panel (measured in layout phase, zero recomposition per drag pixel)
        if (isStoriesLayerMounted) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val frac = ((headerOffsetPxState.floatValue + storiesHeightPx) / storiesHeightPx).coerceIn(0f, 1f)
                        val targetH = (storiesHeightPx * frac).roundToInt().coerceIn(0, constraints.maxHeight)
                        val placeable = measurable.measure(
                            constraints.copy(minHeight = 0, maxHeight = storiesHeightPx.roundToInt().coerceAtMost(constraints.maxHeight))
                        )
                        layout(placeable.width, targetH) {
                            placeable.placeRelative(0, targetH - placeable.height)
                        }
                    }
                    .clipToBounds()
                    .graphicsLayer {
                        alpha = ((headerOffsetPxState.floatValue + storiesHeightPx) / storiesHeightPx).coerceIn(0f, 1f)
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                ) {
                    StoryStrip(
                        stories = displayPersistedStories,
                        uid = currentUserId,
                        ownerAvatar = activeAccount?.profilePicUrl,
                        streams = activeStreams,
                        settings = storySettings,
                        onCreate = { showPersistedStoryComposer = true },
                        onLive = { navController.navigate("broadcast/$it") },
                        onStoryClick = { selectedPersistedStory = it }
                    )
                }
            }
        }

        // Stage 2 element: Search Bar (measured in layout phase, zero recomposition per drag pixel)
        if (isSearchLayerMounted) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val frac = ((headerOffsetPxState.floatValue + maxHeaderHeightPx) / searchHeightPx).coerceIn(0f, 1f)
                        val targetH = (searchHeightPx * frac).roundToInt().coerceIn(0, constraints.maxHeight)
                        val placeable = measurable.measure(
                            constraints.copy(minHeight = 0, maxHeight = searchHeightPx.roundToInt().coerceAtMost(constraints.maxHeight))
                        )
                        layout(placeable.width, targetH) {
                            placeable.placeRelative(0, (targetH - placeable.height) / 2)
                        }
                    }
                    .clipToBounds()
                    .graphicsLayer {
                        val frac = ((headerOffsetPxState.floatValue + maxHeaderHeightPx) / searchHeightPx).coerceIn(0f, 1f)
                        alpha = frac
                    }
            ) {
                val searchPlaceholder = when (currentTab) {
                    is ChatTabItem.All -> "Поиск чатов и людей"
                    is ChatTabItem.Personal -> "Поиск личных чатов"
                    is ChatTabItem.Groups -> "Поиск групп"
                    is ChatTabItem.Channels -> "Поиск каналов"
                    is ChatTabItem.Bots -> "Поиск ботов"
                    is ChatTabItem.Custom -> "Поиск в папке «${currentTab.title}»"
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.Center)
                        .graphicsLayer {
                            val frac = ((headerOffsetPxState.floatValue + maxHeaderHeightPx) / searchHeightPx).coerceIn(0f, 1f)
                            val s = (0.75f + 0.25f * frac).coerceIn(0.75f, 1f)
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                        }
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                OutlinedTextField(
                    value = currentQuery,
                    onValueChange = { tabSearchQueries = tabSearchQueries + (currentTab.key to it) },
                    placeholder = { 
                        Text(
                            text = searchPlaceholder, 
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp)
                        ) 
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) },
                    trailingIcon = {
                        if (currentQuery.isNotEmpty()) {
                            IconButton(onClick = { tabSearchQueries = tabSearchQueries - currentTab.key }) {
                                Icon(Icons.Filled.Close, contentDescription = "Очистить поиск", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(searchFocusRequester)
                        .semantics {
                            contentDescription = "Поиск в папке ${tabs.getOrNull(safeTabIndex)?.title ?: "Все"}"
                        },
                        colors = kuoteXSearchColors(),
                        shape = CircleShape,
                    singleLine = true
                )
            }
        }
        }

        val unreadCountsByTab = remember(chats, tabs) {
            val activeChats = chats.filter { !it.isArchived && !it.isBlocked }
            val map = HashMap<String, Int>(tabs.size)
            for (tabItem in tabs) {
                map[tabItem.key] = when (tabItem) {
                    is ChatTabItem.All -> activeChats.sumOf { it.unreadCount }
                    is ChatTabItem.Personal -> activeChats.sumOf { if (!it.isGroup && !it.isChannel && !it.isBot) it.unreadCount else 0 }
                    is ChatTabItem.Groups -> activeChats.sumOf { if (it.isGroup) it.unreadCount else 0 }
                    is ChatTabItem.Channels -> activeChats.sumOf { if (it.isChannel) it.unreadCount else 0 }
                    is ChatTabItem.Bots -> activeChats.sumOf { if (it.isBot) it.unreadCount else 0 }
                    is ChatTabItem.Custom -> activeChats.sumOf { if (tabItem.folder.matches(it)) it.unreadCount else 0 }
                }
            }
            map
        }

        ScrollableTabRow(
            selectedTabIndex = safeTabIndex,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            edgePadding = 10.dp,
            divider = {},
            indicator = {},
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
        ) {
            tabs.forEachIndexed { index, tabItem ->
                val isSelected = safeTabIndex == index
                val tabSemanticLabel = when (tabItem) {
                    is ChatTabItem.All -> "Все чаты"
                    is ChatTabItem.Personal -> "Личные чаты"
                    is ChatTabItem.Groups -> "Группы"
                    is ChatTabItem.Channels -> "Каналы"
                    is ChatTabItem.Bots -> "Боты"
                    is ChatTabItem.Custom -> tabItem.title
                }
                val tabUnreadCount = unreadCountsByTab[tabItem.key] ?: 0

                val isPressing = pressingTabIndex == index
                val tabScale by animateFloatAsState(
                    targetValue = if (isPressing) 0.95f else 1.0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessLow
                    ),
                    label = "tab_scale_$index"
                )

                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = tabScale
                            scaleY = tabScale
                        }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 2.dp, vertical = 5.dp)
                        .clip(CircleShape)
                        .background(when {
                            isPressing -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            else -> Color.Transparent
                        })
                        .pointerInput(tabItem, index) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val downPosition = down.position
                                val touchSlop = viewConfiguration.touchSlop
                                val startTime = System.currentTimeMillis()
                                var holdConditionMet = false

                                pressingTabIndex = index
                                pressHoldProgress = 0f

                                // Exact 2-second (2000 ms) timer response system
                                val timerJob = coroutineScope.launch {
                                    val totalDurationMs = 2000L
                                    val stepMs = 40L
                                    var elapsedMs = 0L
                                    while (elapsedMs < totalDurationMs) {
                                        delay(stepMs)
                                        elapsedMs += stepMs
                                        if (pressingTabIndex == index) {
                                            pressHoldProgress = (elapsedMs.toFloat() / totalDurationMs).coerceIn(0f, 1f)
                                        }
                                    }
                                    // 2-SECOND CONDITION IS MET!
                                    holdConditionMet = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    activeMenuTab = tabItem
                                    pressingTabIndex = null
                                    pressHoldProgress = 0f
                                }

                                var pointerUp: PointerInputChange? = null
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val currentChange = event.changes.firstOrNull { it.id == down.id } ?: break

                                    // Condition Check: If moved beyond touch slop, user is scrolling tabs
                                    val distance = (currentChange.position - downPosition).getDistance()
                                    if (distance > touchSlop) {
                                        timerJob.cancel()
                                        if (pressingTabIndex == index) {
                                            pressingTabIndex = null
                                            pressHoldProgress = 0f
                                        }
                                        break
                                    }

                                    if (!currentChange.pressed) {
                                        pointerUp = currentChange
                                        timerJob.cancel()
                                        if (pressingTabIndex == index) {
                                            pressingTabIndex = null
                                            pressHoldProgress = 0f
                                        }
                                        break
                                    }
                                }

                                // If released before 2 seconds and condition was not met, this is a regular tap!
                                if (pointerUp != null && !holdConditionMet) {
                                    val elapsed = System.currentTimeMillis() - startTime
                                    if (elapsed < 2000L) {
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(index)
                                        }
                                    }
                                }
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .semantics {
                            role = Role.Tab
                            selected = isSelected
                            contentDescription = "Вкладка $tabSemanticLabel"
                            onClick {
                                coroutineScope.launch { pagerState.animateScrollToPage(index) }
                                true
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (tabItem.emoji != null) {
                                Text(tabItem.emoji!!, fontSize = 14.sp)
                                Spacer(Modifier.width(4.dp))
                            } else if (tabItem is ChatTabItem.Custom && tabItem.colorHex != null) {
                                val dotColor = runCatching { Color(android.graphics.Color.parseColor(tabItem.colorHex)) }.getOrDefault(MaterialTheme.colorScheme.primary)
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                text = tabItem.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (tabUnreadCount > 0) {
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = tabUnreadCount.toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        // Animated progress indicator during 2-second hold
                        if (isPressing && pressHoldProgress > 0.05f) {
                            Spacer(Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(pressHoldProgress)
                                    .height(2.dp)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                }
            }
        }

        com.example.ui.audio.CompactAudioTopPlayerBar(
            controller = profileAudioPlayer,
            onJumpToMessage = { showProfilePlaylistSheet = true },
            onOpenExpandedPlayer = { showProfilePlaylistSheet = true }
        )

        val archivedCount = remember(chats) { chats.count { it.isArchived && !it.isBlocked } }
        val emptySearchResults = remember { DatabaseSearchResults() }

        HorizontalPager(
            state = pagerState,
            key = { tabs[it].key },
            beyondViewportPageCount = 1,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            val pageTab = tabs.getOrElse(page) { ChatTabItem.All }
            val pageQuery = tabSearchQueries[pageTab.key] ?: ""

            val pageFilteredChats = remember(chats, pageTab, pageQuery) {
                chats.filter { chat ->
                    !chat.isBlocked &&
                    !chat.isArchived &&
                    (pageQuery.isBlank() || 
                    chat.title.contains(pageQuery, ignoreCase = true) || 
                    chat.lastMessage.contains(pageQuery, ignoreCase = true)) &&
                    when (pageTab) {
                        is ChatTabItem.All -> true
                        is ChatTabItem.Personal -> !chat.isGroup && !chat.isChannel && !chat.isBot
                        is ChatTabItem.Groups -> chat.isGroup
                        is ChatTabItem.Channels -> chat.isChannel
                        is ChatTabItem.Bots -> chat.isBot
                        is ChatTabItem.Custom -> pageTab.folder.matches(chat)
                    }
                }.sortedWith(
                    compareByDescending<Chat> { it.isPinned }
                        .thenByDescending { if (it.isPinned) it.pinnedTimestamp.takeIf { t -> t > 0L } ?: it.lastMessageTimestamp else it.lastMessageTimestamp }
                )
            }

            val pageDbSearchResults: DatabaseSearchResults = if (pageQuery.isBlank()) {
                emptySearchResults
            } else {
                val searchFlow = remember(pageQuery, pageTab) {
                    val searchCategoryIndex = when (pageTab) {
                        is ChatTabItem.All -> 0
                        is ChatTabItem.Personal -> 1
                        is ChatTabItem.Groups -> 2
                        is ChatTabItem.Channels -> 3
                        is ChatTabItem.Bots -> 4
                        is ChatTabItem.Custom -> 0
                    }
                    viewModel.searchDatabase(pageQuery, searchCategoryIndex)
                }
                val collected by key(searchFlow) {
                    val searchingPeople = pageQuery.trim().removePrefix("@").isNotBlank() &&
                        (pageTab is ChatTabItem.All || pageTab is ChatTabItem.Personal || pageTab is ChatTabItem.Custom)
                    searchFlow.collectAsStateWithLifecycle(
                        initialValue = if (searchingPeople) DatabaseSearchResults(directoryStatus = DirectoryStatus.LOADING)
                        else emptySearchResults
                    )
                }
                collected
            }

            val pageListState = tabListStates[page]

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
            ) {
                LazyColumn(
                    state = pageListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 84.dp)
                ) {
                    if (pageQuery.isBlank() && page == 0 && archivedCount > 0) {
                        item(key = "archived_chats_row", contentType = "archived_header") {
                            ListItem(
                                headlineContent = { Text("Архив", fontWeight = FontWeight.Bold) },
                                supportingContent = { Text("Чатов в архиве: $archivedCount") },
                                leadingContent = {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Filled.Archive, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                modifier = Modifier
                                    .clickable(
                                        onClick = { navController.navigate("archived_chats") },
                                        onClickLabel = "Открыть архивные чаты"
                                    )
                                    .semantics(mergeDescendants = true) {
                                        role = Role.Button
                                        contentDescription = "Архивные чаты, $archivedCount чатов"
                                    }
                            )
                        }
                    }

                    if (pageQuery.isNotBlank() && pageFilteredChats.isNotEmpty() && !pageDbSearchResults.isEmpty) {
                        item(key = "search_local_header", contentType = "section_header") {
                            Text(
                                "Чаты и сообщения",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp)
                            )
                        }
                    }

                    // Empty state when folder has no chats yet
                    if (pageFilteredChats.isEmpty() && pageQuery.isBlank()) {
                        item(key = "empty_folder_state", contentType = "empty_state") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp, horizontal = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(pageTab.emoji ?: "📁", fontSize = 44.sp)
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = if (pageTab is ChatTabItem.Custom) "В папке «${pageTab.title}» пока нет чатов" else "В этой вкладке пока нет чатов",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = when (pageTab) {
                                            is ChatTabItem.Custom -> "Нажмите «Настроить папку», чтобы добавить чаты или настроить правила включения."
                                            is ChatTabItem.Groups -> "Создайте группу или присоединитесь по приглашению."
                                            is ChatTabItem.Channels -> "Здесь появятся каналы, на которые вы подпишетесь."
                                            is ChatTabItem.Bots -> "Найдите бота по имени или @username и начните диалог."
                                            else -> "Найдите собеседника по имени или @username и напишите первое сообщение."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                    if (pageTab is ChatTabItem.Custom) {
                                        Spacer(Modifier.height(16.dp))
                                        FilledTonalButton(
                                            onClick = {
                                                navController.navigate(AppDestinations.folderEditRoute(pageTab.folder.id))
                                            }
                                        ) {
                                            Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("Настроить папку")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    items(
                        items = pageFilteredChats,
                        key = { it.id },
                        contentType = { "chat_item" }
                    ) { chat ->
                        val chatFolderTags = remember(customFolders, chatTagsEnabled, chat) {
                            if (!chatTagsEnabled) emptyList()
                            else {
                                customFolders
                                    .filter { it.matches(chat) }
                                    .map { f ->
                                        val col = runCatching { Color(android.graphics.Color.parseColor(f.colorHex)) }
                                            .getOrDefault(Color(0xFF2196F3))
                                        FolderTagInfo(f.name, col)
                                    }
                            }
                        }

                        if (chat.isSecret) {
                            val enter = { navController.navigateSafe("chat/${chat.id}") }
                            ChatListItem(chat = chat, onClick = enter, onAvatarClick = enter, onLongClick = enter,
                                secretPeer = secretPeers[chat.id.removePrefix(com.example.data.secret.SECRET_PREFIX)])
                        } else SwipeableChatListItem(
                            chat = chat, 
                            isTyping = typingChats.contains(chat.id),
                            draftText = drafts[chat.id],
                            viewModel = viewModel,
                            folderTags = chatFolderTags,
                            onClick = { 
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                navController.navigateSafe("chat/${chat.id}") 
                            },
                            onAvatarClick = { 
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                navController.navigateSafe("profile/${chat.id}") 
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                selectedChatForAction = chat
                            }
                        )
                    }

                    // --- Database Search Results ---
                    if (pageQuery.isNotBlank()) {
                        val nonLocalChannels = pageDbSearchResults.channels.filter { ch -> pageFilteredChats.none { it.id == ch.id } }
                        val nonLocalGroups = pageDbSearchResults.groups.filter { gr -> pageFilteredChats.none { it.id == gr.id } }
                        val nonLocalBots = pageDbSearchResults.bots.filter { b -> pageFilteredChats.none { it.id == b.id } }
                        val foundUsers = pageDbSearchResults.users

                        // Channels section
                        if (nonLocalChannels.isNotEmpty()) {
                            item(key = "db_channels_header", contentType = "section_header") {
                                DatabaseSearchSectionHeader(
                                    title = "Публичные каналы",
                                    icon = Icons.Filled.Campaign,
                                    count = nonLocalChannels.size
                                )
                            }
                            items(nonLocalChannels, key = { "db_channel_${it.id}" }, contentType = { "db_search_row" }) { channel ->
                                ChannelSearchResultItem(
                                    channel = channel,
                                    onClick = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                        viewModel.openOrCreateChat(channel)
                                        navController.navigateSafe("chat/${channel.id}")
                                    }
                                )
                            }
                        }

                        // Groups section
                        if (nonLocalGroups.isNotEmpty()) {
                            item(key = "db_groups_header", contentType = "section_header") {
                                DatabaseSearchSectionHeader(
                                    title = "Публичные группы",
                                    icon = Icons.Filled.Group,
                                    count = nonLocalGroups.size
                                )
                            }
                            items(nonLocalGroups, key = { "db_group_${it.id}" }, contentType = { "db_search_row" }) { group ->
                                GroupSearchResultItem(
                                    group = group,
                                    onClick = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                        viewModel.openOrCreateChat(group)
                                        navController.navigateSafe("chat/${group.id}")
                                    }
                                )
                            }
                        }

                        // Bots section
                        if (nonLocalBots.isNotEmpty()) {
                            item(key = "db_bots_header", contentType = "section_header") {
                                DatabaseSearchSectionHeader(
                                    title = "Боты KuoteX",
                                    icon = Icons.Filled.SmartToy,
                                    count = nonLocalBots.size
                                )
                            }
                            items(nonLocalBots, key = { "db_bot_${it.id}" }, contentType = { "db_search_row" }) { bot ->
                                BotSearchResultItem(
                                    bot = bot,
                                    onClick = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                        viewModel.openOrCreateBotChat(bot)
                                        navController.navigateSafe("chat/${bot.id}")
                                    }
                                )
                            }
                        }

                        // Users section
                        if (foundUsers.isNotEmpty()) {
                            item(key = "db_users_header", contentType = "section_header") {
                                DatabaseSearchSectionHeader(
                                    title = if (safeTabIndex == 1) "Найденные пользователи" else "Пользователи",
                                    icon = Icons.Filled.Person,
                                    count = foundUsers.size
                                )
                            }
                            items(foundUsers, key = { "db_user_${it.id}" }, contentType = { "db_search_row" }) { user ->
                                UserSearchResultItem(
                                    user = user,
                                    onClick = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                        viewModel.openOrCreateUserChat(user, user.id in pageDbSearchResults.directoryUserIds) { id ->
                                            navController.navigateSafe("chat/$id")
                                        }
                                    },
                                    onAvatarClick = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                        viewModel.openOrCreateUserChat(user, user.id in pageDbSearchResults.directoryUserIds) { id ->
                                            navController.navigateSafe("profile/$id")
                                        }
                                    }
                                )
                            }
                        }

                        if (pageDbSearchResults.directoryStatus != DirectoryStatus.READY) {
                            item(key = "directory_status") {
                                val status = when (pageDbSearchResults.directoryStatus) {
                                    DirectoryStatus.LOADING -> "Ищем пользователей…"
                                    DirectoryStatus.CACHED -> "Ожидаем подключения к базе пользователей…"
                                    DirectoryStatus.UNAVAILABLE -> "Поиск пользователей недоступен. Показаны локальные результаты."
                                    DirectoryStatus.READY -> ""
                                }
                                Text(status, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else if (pageFilteredChats.isEmpty() && pageDbSearchResults.isEmpty) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp, horizontal = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SearchOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(64.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = "Ничего не найдено",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    val hintText = when (safeTabIndex) {
                                        0 -> "Попробуйте изменить название канала, группы, @username или имя"
                                        1 -> "Попробуйте поискать пользователя по @username или имени"
                                        2 -> "Попробуйте ввести другое название группы"
                                        3 -> "Попробуйте ввести другое название канала"
                                        4 -> "Попробуйте ввести @username или имя бота"
                                        else -> "Попробуйте изменить поисковый запрос"
                                    }
                                    Text(
                                        text = hintText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Telegram Folder Context Bottom Sheet (Triggered after 2 seconds hold condition)
        if (activeMenuTab != null) {
            val menuTab = activeMenuTab!!
            val tabChats = remember(menuTab, chats) {
                when (menuTab) {
                    is ChatTabItem.All -> chats.filter { !it.isArchived && !it.isBlocked }
                    is ChatTabItem.Personal -> chats.filter { !it.isGroup && !it.isChannel && !it.isBot && !it.isArchived && !it.isBlocked }
                    is ChatTabItem.Groups -> chats.filter { it.isGroup && !it.isArchived && !it.isBlocked }
                    is ChatTabItem.Channels -> chats.filter { it.isChannel && !it.isArchived && !it.isBlocked }
                    is ChatTabItem.Bots -> chats.filter { it.isBot && !it.isArchived && !it.isBlocked }
                    is ChatTabItem.Custom -> chats.filter { !it.isArchived && !it.isBlocked && menuTab.folder.matches(it) }
                }.filterNot { it.isSecret }
            }
            val isAllMuted = tabChats.isNotEmpty() && tabChats.all { it.isMuted }

            ModalBottomSheet(
                onDismissRequest = { activeMenuTab = null },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                dragHandle = { BottomSheetDefaults.DragHandle() }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 32.dp)
                ) {
                    // Header with Folder Icon/Emoji, Title, and Chat Count
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (menuTab.emoji != null) {
                                Text(menuTab.emoji!!, fontSize = 22.sp)
                            } else if (menuTab is ChatTabItem.Custom && menuTab.colorHex != null) {
                                val dotColor = runCatching { Color(android.graphics.Color.parseColor(menuTab.colorHex)) }.getOrDefault(MaterialTheme.colorScheme.primary)
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                            } else {
                                Icon(
                                    Icons.Filled.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        Spacer(Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = menuTab.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            val unreadInFolder = tabChats.sumOf { it.unreadCount }
                            Text(
                                text = "${tabChats.size} чатов" + if (unreadInFolder > 0) " • $unreadInFolder непрочитанных" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(onClick = { activeMenuTab = null }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Закрыть",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    // 1. Изменить порядок
                    FolderMenuActionItem(
                        icon = Icons.Filled.SwapHoriz,
                        title = "Изменить порядок",
                        subtitle = "Переместить или скрыть вкладки папок",
                        onClick = {
                            activeMenuTab = null
                            navController.navigate(AppDestinations.SETTINGS_FOLDERS)
                        }
                    )

                    // 2. Настроить папку
                    FolderMenuActionItem(
                        icon = Icons.Filled.Tune,
                        title = if (menuTab is ChatTabItem.Custom) "Настроить папку" else "Настроить папки",
                        subtitle = if (menuTab is ChatTabItem.Custom) "Редактировать фильтры и чаты" else "Управление всеми папками",
                        onClick = {
                            activeMenuTab = null
                            if (menuTab is ChatTabItem.Custom) {
                                navController.navigate(AppDestinations.folderEditRoute(menuTab.folder.id))
                            } else {
                                navController.navigate(AppDestinations.SETTINGS_FOLDERS)
                            }
                        }
                    )

                    // 3. Выкл./Вкл. уведомления
                    FolderMenuActionItem(
                        icon = if (isAllMuted) Icons.Filled.Notifications else Icons.Filled.NotificationsOff,
                        title = if (isAllMuted) "Вкл. уведомления" else "Выкл. уведомления",
                        subtitle = if (isAllMuted) "Включить звук для чатов этой папки" else "Отключить звук для чатов этой папки",
                        onClick = {
                            activeMenuTab = null
                            val newMuteState = !isAllMuted
                            viewModel.toggleChatsMute(tabChats.map { it.id }, newMuteState)
                            Toast.makeText(
                                context,
                                if (newMuteState) "Уведомления для папки отключены" else "Уведомления для папки включены",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    )

                    // 4. Прочитать все
                    FolderMenuActionItem(
                        icon = Icons.Default.DoneAll,
                        title = "Прочитать все",
                        subtitle = "Сбросить счетчики непрочитанных сообщений",
                        onClick = {
                            activeMenuTab = null
                            val unreadIds = tabChats.filter { it.unreadCount > 0 }.map { it.id }
                            viewModel.markChatsAsRead(unreadIds.ifEmpty { tabChats.map { it.id } }, currentUserId)
                            Toast.makeText(context, "Все чаты в папке прочитаны", Toast.LENGTH_SHORT).show()
                        }
                    )

                    // 5. Поделиться
                    FolderMenuActionItem(
                        icon = Icons.Filled.Share,
                        title = "Поделиться",
                        subtitle = "Создать ссылку-приглашение на папку",
                        onClick = {
                            activeMenuTab = null
                            if (menuTab is ChatTabItem.Custom) {
                                showShareFolderDialog = menuTab.folder
                            } else {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    putExtra(Intent.EXTRA_TEXT, "Присоединяйтесь ко мне в KuoteX Messenger: https://kuotex.me")
                                    type = "text/plain"
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Поделиться"))
                            }
                        }
                    )

                    // 6. Удалить папку (для кастомных папок)
                    if (menuTab is ChatTabItem.Custom) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                        FolderMenuActionItem(
                            icon = Icons.Filled.Delete,
                            title = "Удалить папку",
                            subtitle = "Папка будет удалена, чаты останутся в общем списке",
                            isDestructive = true,
                            onClick = {
                                activeMenuTab = null
                                showDeleteFolderDialog = menuTab.folder
                            }
                        )
                    }
                }
            }
        }

        // Delete Folder Dialog
        if (showDeleteFolderDialog != null) {
            val folder = showDeleteFolderDialog!!
            AlertDialog(
                onDismissRequest = { showDeleteFolderDialog = null },
                shape = RoundedCornerShape(24.dp),
                title = { Text("Удалить папку?", fontWeight = FontWeight.Bold) },
                text = {
                    Text("Вы уверены, что хотите удалить папку «${folder.name}»? Чаты останутся в общем списке чатов.")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deleteChatFolder(folder.id)
                            showDeleteFolderDialog = null
                            Toast.makeText(context, "Папка «${folder.name}» удалена", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF44336))
                    ) {
                        Text("Удалить", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteFolderDialog = null }) {
                        Text("Отмена")
                    }
                }
            )
        }

        // Share Folder Dialog
        if (showShareFolderDialog != null) {
            val folder = showShareFolderDialog!!
            val inviteUrl = "https://kuotex.me/addlist/${folder.id.take(8)}"
            AlertDialog(
                onDismissRequest = { showShareFolderDialog = null },
                shape = RoundedCornerShape(24.dp),
                icon = {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(folder.emoji ?: "📁", fontSize = 28.sp)
                    }
                },
                title = {
                    Text("Поделиться папкой «${folder.name}»", textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontWeight = FontWeight.Bold)
                },
                text = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "Любой пользователь с этой ссылкой сможет добавить папку «${folder.name}» и состоящие в ней публичные чаты.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    inviteUrl,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                putExtra(Intent.EXTRA_TEXT, "Добавить папку с чатами «${folder.name}» в KuoteX:\n$inviteUrl")
                                type = "text/plain"
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Поделиться ссылкой"))
                            showShareFolderDialog = null
                        }
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Поделиться")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(inviteUrl))
                            Toast.makeText(context, "Ссылка скопирована в буфер обмена", Toast.LENGTH_SHORT).show()
                            showShareFolderDialog = null
                        }
                    ) {
                        Text("Копировать")
                    }
                }
            )
        }

        // Long-Press Chat Action Bottom Sheet (Pin, Mute, Archive, Delete)
        selectedChatForAction?.let { targetChat ->
            ChatActionBottomSheet(
                chat = targetChat,
                onDismiss = { selectedChatForAction = null },
                onTogglePin = {
                    viewModel.togglePinChat(targetChat.id) {
                        Toast.makeText(context, "Закреплено максимум $it чатов. Открепите один, чтобы закрепить новый.", Toast.LENGTH_LONG).show()
                    }
                    selectedChatForAction = null
                },
                onToggleMute = {
                    viewModel.toggleMute(targetChat.id, !targetChat.isMuted)
                    Toast.makeText(context, if (targetChat.isMuted) "Звук включен" else "Уведомления отключены", Toast.LENGTH_SHORT).show()
                    selectedChatForAction = null
                },
                onToggleArchive = {
                    viewModel.toggleArchive(targetChat.id, !targetChat.isArchived)
                    Toast.makeText(context, if (targetChat.isArchived) "Чат возвращен из архива" else "Чат перенесен в архив", Toast.LENGTH_SHORT).show()
                    selectedChatForAction = null
                },
                onDelete = {
                    viewModel.deleteChat(targetChat.id)
                    Toast.makeText(context, "Чат удален", Toast.LENGTH_SHORT).show()
                    selectedChatForAction = null
                }
            )
        }

    }

        if (showPersistedStoryComposer) {
            StoryComposerSheet(
                viewModel = viewModel,
                ownerId = currentUserId,
                ownerType = "profile",
                ownerName = activeAccount?.displayName?.ifBlank { "Моя история" } ?: "Моя история",
                onLive = { showPersistedStoryComposer = false; navController.navigateSafe("broadcast") },
            onDismiss = { showPersistedStoryComposer = false }
            )
        }

    selectedPersistedStory?.let { selected ->
        StoryPlayback(viewModel, navController, selected, displayPersistedStories, storySettings) {
            selectedPersistedStory = null
        }
    }

    if (showProfilePlaylistSheet) {
        com.example.ui.audio.CompactAudioPlayerSheet(
            controller = profileAudioPlayer,
            onDismiss = { showProfilePlaylistSheet = false },
            accountId = currentUserId,
            onForwardTrack = null,
            showJumpToChat = false
        )
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun SwipeableChatListItem(
    chat: Chat, 
    isTyping: Boolean = false, 
    draftText: String? = null,
    viewModel: AppViewModel, 
    folderTags: List<FolderTagInfo> = emptyList(),
    onClick: () -> Unit, 
    onAvatarClick: () -> Unit = {},
    onLongClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { dismissValue ->
            when (dismissValue) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    // Left-to-right swipe: Toggle Pin/Unpin
                    viewModel.togglePinChat(chat.id) {
                        Toast.makeText(context, "Закреплено максимум $it чатов. Открепите один, чтобы закрепить новый.", Toast.LENGTH_LONG).show()
                    }
                    false // Return false so item smoothly snaps back after action
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    // Right-to-left swipe: Toggle Archive
                    viewModel.toggleArchive(chat.id, !chat.isArchived)
                    true
                }
                else -> false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val color = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> if (chat.isPinned) Color(0xFFE5A00D) else Color(0xFF2AABEE)
                SwipeToDismissBoxValue.EndToStart -> if (chat.isArchived) Color(0xFF4CAF50) else Color(0xFFF44336)
                else -> Color.Transparent
            }
            val icon = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> if (chat.isPinned) Icons.Filled.PushPin else Icons.Filled.PushPin
                SwipeToDismissBoxValue.EndToStart -> if (chat.isArchived) Icons.Filled.Unarchive else Icons.Filled.Archive
                else -> Icons.Filled.Archive
            }
            val label = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> if (chat.isPinned) "Открепить" else "Закрепить"
                SwipeToDismissBoxValue.EndToStart -> if (chat.isArchived) "Вернуть" else "В архив"
                else -> ""
            }
            
            if (dismissState.dismissDirection != SwipeToDismissBoxValue.Settled || dismissState.targetValue != SwipeToDismissBoxValue.Settled) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(color)
                        .padding(horizontal = 20.dp),
                    contentAlignment = if (direction == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd
                ) {
                    if (dismissState.targetValue != SwipeToDismissBoxValue.Settled) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (direction == SwipeToDismissBoxValue.StartToEnd) {
                                Icon(icon, contentDescription = label, tint = Color.White)
                                Spacer(Modifier.width(8.dp))
                                Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            } else {
                                Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Spacer(Modifier.width(8.dp))
                                Icon(icon, contentDescription = label, tint = Color.White)
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.fillMaxSize())
            }
        },
        content = {
            ChatListItem(
                chat = chat, 
                isTyping = isTyping, 
                draftText = draftText,
                folderTags = folderTags,
                onClick = onClick, 
                onAvatarClick = onAvatarClick,
                onLongClick = onLongClick
            )
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatListItem(
    chat: Chat,
    secretPeer: String? = null,
    isTyping: Boolean = false, 
    draftText: String? = null,
    folderTags: List<FolderTagInfo> = emptyList(),
    onClick: () -> Unit, 
    onAvatarClick: () -> Unit = {},
    onLongClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val chatTypeLabel = when {
        chat.isSecret -> "Секретный чат"
        chat.isChannel -> "Канал"
        chat.isGroup -> "Группа"
        chat.isBot -> "Бот"
        else -> "Личный чат"
    }
    val presence = if (chat.isSecret || chat.isGroup || chat.isChannel || chat.isBot || chat.isBlocked) null
        else rememberPresence(chat.id)
    val presenceLabel = presence?.label

    val messageStatusLabel = when {
        isTyping -> "Печатает..."
        !draftText.isNullOrBlank() -> "Черновик: $draftText"
        !chat.lastMessageSenderName.isNullOrEmpty() && (chat.isGroup || chat.lastMessageSenderName == "You") ->
            "${if (chat.lastMessageSenderName == "You") "Вы" else chat.lastMessageSenderName}: ${chat.lastMessage}"
        chat.lastMessage.isNotEmpty() -> chat.lastMessage
        else -> "Нет сообщений"
    }

    val unreadLabel = if (chat.unreadCount > 0) "${chat.unreadCount} непрочитанных сообщений" else null
    val pinnedLabel = if (chat.isPinned) "Закрепленный чат" else null

    val chatItemAccessibilityDescription = remember(
        pinnedLabel,
        chatTypeLabel,
        chat.title,
        presenceLabel,
        messageStatusLabel,
        unreadLabel
    ) {
        listOfNotNull(
            pinnedLabel,
            chatTypeLabel,
            chat.title,
            presenceLabel,
            messageStatusLabel,
            unreadLabel
        ).joinToString(", ")
    }

    val rowModifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
        .background(if (chat.isPinned) MaterialTheme.colorScheme.primary.copy(alpha = 0.065f) else Color.Transparent)

    Row(
        modifier = rowModifier
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                onClickLabel = "Открыть чат ${chat.title}"
            )
            .semantics(mergeDescendants = true) {
                contentDescription = chatItemAccessibilityDescription
                role = Role.Button
            }
            .padding(vertical = 8.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Avatar (cached lookup + GPU hardware bitmap at list thumbnail size)
        val botsVersion by com.example.ui.botapi.BotRegistry.botsVersion.collectAsStateWithLifecycle()
        val isBotFatherChat = remember(chat.id) { chat.id.equals("botfather", ignoreCase = true) }
        val customBotForRow = remember(chat.id, botsVersion) {
            val botObj = com.example.ui.botapi.BotRegistry.getBot(chat.id)
                ?: com.example.ui.botapi.BotRegistry.getCustomBots().find { it.id.equals(chat.id, ignoreCase = true) }
            botObj as? com.example.ui.botapi.CustomBot
        }
        val avatarUrl = customBotForRow?.botPicUri?.takeIf { it.isNotBlank() } ?: rememberChatAvatar(chat)

        Box(Modifier.size(54.dp)) {
            Box(
                modifier = Modifier.fillMaxSize().clip(CircleShape)
                    .clickable(onClickLabel = "Посмотреть профиль ${chat.title}", onClick = onAvatarClick)
                    .semantics {
                        contentDescription = "Аватар ${chat.title}"
                        role = Role.Button
                    },
                contentAlignment = Alignment.Center
            ) {
                when {
                    chat.isSecret && secretPeer != null ->
                        com.example.ui.secret.SecretAvatar(secretPeer, chat.title, Modifier.fillMaxSize())
                    isBotFatherChat -> com.example.ui.bot.BotFatherAvatar(size = 54.dp)
                    chat.id == "saved_messages" -> {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.BookmarkBorder, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(30.dp))
                        }
                    }
                    else -> {
                        ProfileInitials(chat.title, Modifier.fillMaxSize())
                        if (avatarUrl != null) AsyncImage(
                            model = remember(avatarUrl, context) {
                                ImageRequest.Builder(context).data(avatarUrl).size(144).crossfade(120).build()
                            },
                            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
            if (presence?.online == true) OnlineAvatarDot(Modifier.align(Alignment.BottomEnd))
        }
        
        Spacer(modifier = Modifier.width(12.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (chat.isSecret) {
                    Icon(Icons.Filled.Lock, contentDescription = "Секретный чат", modifier = Modifier.size(15.dp), tint = com.example.ui.secret.secretTint())
                    Spacer(Modifier.width(4.dp))
                } else if (chat.isChannel) {
                    Icon(Icons.Filled.Campaign, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(4.dp))
                } else if (chat.isGroup) {
                    Icon(Icons.Filled.Groups, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(4.dp))
                } else if (chat.isBot && !isBotFatherChat) {
                    Icon(Icons.Filled.SmartToy, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = chat.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (chat.isSecret) com.example.ui.secret.secretTint() else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (chat.isMuted) {
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Filled.VolumeOff, "Уведомления выключены", Modifier.size(15.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (isBotFatherChat) {
                    Spacer(Modifier.width(5.dp))
                    com.example.ui.bot.TelegramVerifiedBadge(size = 16.dp)
                }

                if (folderTags.isNotEmpty()) {
                    folderTags.take(2).forEach { tag ->
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(tag.color)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = tag.name.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color.White
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            if (isTyping) {
                Text(
                    text = "печатает…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            } else if (!draftText.isNullOrBlank()) {
                val annotatedDraft = buildAnnotatedString {
                    withStyle(style = SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)) {
                    append("Черновик: ")
                    }
                    append(draftText)
                }
                Text(
                    text = annotatedDraft,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            } else {
                if (!chat.lastMessageSenderName.isNullOrEmpty() && (chat.isGroup || chat.lastMessageSenderName == "You")) {
                    val annotatedText = buildAnnotatedString {
                        withStyle(style = SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)) {
                        append(if (chat.lastMessageSenderName == "You") "Вы: " else "${chat.lastMessageSenderName}: ")
                        }
                        append(chat.lastMessage)
                    }
                    Text(
                        text = annotatedText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                } else if (chat.lastMessage.isNotEmpty()) {
                    Text(
                        text = chat.lastMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                    text = presenceLabel ?: "Нет сообщений",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Trailing column: Pin indicator, timestamp, and unread count
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.Center
        ) {
            // Visual Indicator: Pin Icon and Timestamp
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                if (chat.isPinned) {
                    Icon(Icons.Filled.PushPin, "Закреплен", Modifier.size(14.dp).graphicsLayer(rotationZ = 45f),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                }

                if (chat.lastMessageTimestamp > 0L) {
                    val timeStr = remember(chat.lastMessageTimestamp) {
                        ChatDateTimeFormatter.formatChatListTimestamp(chat.lastMessageTimestamp)
                    }
                    Text(
                        text = timeStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            if (chat.unreadCount > 0) {
                UnreadCounter(chat.unreadCount, chat.isMuted)
            } else Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatActionBottomSheet(
    chat: Chat,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E242C),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            // Header with chat name and type
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    val icon = when {
                        chat.isSecret -> Icons.Filled.Lock
                        chat.isChannel -> Icons.Filled.Campaign
                        chat.isGroup -> Icons.Filled.Groups
                        chat.isBot -> Icons.Filled.SmartToy
                        else -> Icons.Filled.Person
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chat.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            chat.isSecret -> "Секретный чат"
                            chat.isChannel -> "Канал"
                            chat.isGroup -> "Группа"
                            chat.isBot -> "Бот"
                            else -> "Личный чат"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Spacer(Modifier.height(6.dp))

            // 1. Pin / Unpin
            ChatActionMenuItem(
                icon = Icons.Filled.PushPin,
                title = if (chat.isPinned) "Открепить" else "Закрепить",
                subtitle = if (chat.isPinned) "Убрать из начала списка" else "Закрепить вверху списка",
                tint = if (chat.isPinned) Color(0xFFE5A00D) else Color(0xFF2AABEE),
                onClick = onTogglePin
            )

            // 2. Mute / Unmute
            ChatActionMenuItem(
                icon = if (chat.isMuted) Icons.Filled.Notifications else Icons.Filled.NotificationsOff,
                title = if (chat.isMuted) "Включить звук" else "Без звука",
                subtitle = if (chat.isMuted) "Включить уведомления" else "Отключить звук уведомлений",
                tint = Color.White.copy(alpha = 0.85f),
                onClick = onToggleMute
            )

            // 3. Archive / Unarchive
            ChatActionMenuItem(
                icon = if (chat.isArchived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                title = if (chat.isArchived) "Вернуть из архива" else "В архив",
                subtitle = if (chat.isArchived) "Переместить в общий список" else "Скрыть в папку архива",
                tint = Color.White.copy(alpha = 0.85f),
                onClick = onToggleArchive
            )

            // 4. Delete Chat
            ChatActionMenuItem(
                icon = Icons.Filled.Delete,
                title = "Удалить чат",
                subtitle = "Удалить переписку и историю",
                tint = Color(0xFFFF5252),
                isDestructive = true,
                onClick = onDelete
            )

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ChatActionMenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDestructive) Color(0xFFFF5252) else Color.White
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.5f)
                )
            }
        }
    }
}

@Composable
fun DatabaseSearchSectionHeader(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    count: Int
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.weight(1f))
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = CircleShape
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
fun UserSearchResultItem(
    user: UserAccount,
    onClick: () -> Unit,
    onAvatarClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .clickable(onClick = onAvatarClick),
            contentAlignment = Alignment.Center
        ) {
            if (user.profilePicUrl.isNotBlank()) {
                AsyncImage(
                    model = user.profilePicUrl,
                    contentDescription = user.displayName,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Text(
                    text = (user.displayName.ifBlank { user.username }).take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = user.displayName.ifBlank { user.username },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (user.username.startsWith("@")) user.username else "@${user.username}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
                if (user.bio.isNotBlank()) {
                    Text(
                        text = " • ${user.bio}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
        }
        Icon(
            imageVector = Icons.Filled.Chat,
            contentDescription = "Написать",
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun BotSearchResultItem(
    bot: BotSearchResult,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.SmartToy,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = bot.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = "BOT",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (bot.username.startsWith("@")) bot.username else "@${bot.username}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Medium
                )
                if (bot.description.isNotBlank()) {
                    Text(
                        text = " • ${bot.description}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun ChannelSearchResultItem(
    channel: Chat,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.tertiaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Campaign,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = channel.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = "Канал",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = channel.lastMessage.ifBlank { "Публичный канал KuoteX" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun GroupSearchResultItem(
    group: Chat,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Group,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = group.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = "Группа",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = group.lastMessage.ifBlank { "Публичная группа сообщества" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun SettingsScreen(viewModel: AppViewModel) {
    val theme by viewModel.theme.collectAsState()
    val isAutoThemeEnabled by viewModel.isAutoThemeEnabled.collectAsState()
    val customPrimary by viewModel.customPrimaryColor.collectAsState()
    val customSecondary by viewModel.customSecondaryColor.collectAsState()
    val batterySaverEnabled by viewModel.batterySaverEnabled.collectAsState()
    val themeOpacity by viewModel.themeOpacity.collectAsState()
    val favoriteThemes by viewModel.favoriteThemes.collectAsState()
    
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val context = LocalContext.current
    
    val activeAccount = LocalActiveAccount.current ?: return

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(24.dp))

        // 2FA Setting
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha=0.7f))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Two-Factor Authentication",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text("Secure your account with 2FA", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = activeAccount.is2FAEnabled,
                    onCheckedChange = { viewModel.toggle2FA(activeAccount.id, activeAccount.is2FAEnabled) }
                )
            }
        }

        // Push Notifications Setting
        Card(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha=0.7f))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Push Notifications",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text("Real-time message alerts", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                var notificationsEnabled by remember { mutableStateOf(true) }
                Switch(
                    checked = notificationsEnabled,
                    onCheckedChange = { notificationsEnabled = it }
                )
            }
        }

        // Auto Theme Seting
        Card(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha=0.7f))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Auto Theme Switcher",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text("Switch between Cherry Blossom (Day) and Neon Moon (Night)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = isAutoThemeEnabled,
                    onCheckedChange = { viewModel.setAutoThemeEnabled(it) }
                )
            }
        }

        // Battery Saver Setting
        Card(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha=0.7f))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Battery Saver",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text("Reduce background animation frame rates", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = batterySaverEnabled,
                    onCheckedChange = { viewModel.setBatterySaverEnabled(it) }
                )
            }
        }

        // Theme Opacity
        Card(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha=0.7f))
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Theme Opacity / Dimness", style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = themeOpacity,
                    onValueChange = { viewModel.setThemeOpacity(it) },
                    valueRange = 0f..1f,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Primary Accent Color
        Spacer(Modifier.height(24.dp))
        Text("Custom UI Colors", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
             val defaultColors = listOf(Color(0xFFFF007F), Color(0xFF00FFFF), Color(0xFF39FF14), Color(0xFFFF00FF), Color(0xFFB500FF), Color(0xFFE4E1E6))
             
             Column(horizontalAlignment = Alignment.CenterHorizontally) {
                 Text("Primary", style = MaterialTheme.typography.bodySmall)
                 LazyRow {
                    items(defaultColors) { color ->
                        Box(
                            modifier = Modifier
                                .padding(4.dp)
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(2.dp, if (customPrimary?.toULong() == color.value) Color.White else Color.Transparent, CircleShape)
                                .clickable { 
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    viewModel.setCustomPrimaryColor(color.value.toLong()) 
                                }
                        )
                    }
                 }
             }
        }

        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
             val defaultColors = listOf(Color(0xFF00E5FF), Color(0xFFFFEA00), Color(0xFFFF2A2A), Color(0xFF9000FF), Color(0xFF20202F))
             
             Column(horizontalAlignment = Alignment.CenterHorizontally) {
                 Text("Secondary", style = MaterialTheme.typography.bodySmall)
                 LazyRow {
                    items(defaultColors) { color ->
                        Box(
                            modifier = Modifier
                                .padding(4.dp)
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(2.dp, if (customSecondary?.toULong() == color.value) Color.White else Color.Transparent, CircleShape)
                                .clickable { 
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    viewModel.setCustomSecondaryColor(color.value.toLong()) 
                                }
                        )
                    }
                 }
             }
        }

        Spacer(Modifier.height(24.dp))
        Text("Neon Background Themes", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))

        val themes = listOf(
            AppTheme.NEON_SNOWFLAKES to "Snowflakes",
            AppTheme.NEON_CHERRY_BLOSSOM to "Cherry Blossom",
            AppTheme.NEON_CONFETTI to "Confetti",
            AppTheme.NEON_MOON to "Moon Sky",
            AppTheme.NEON_ROOM_FOG to "Yellow Fog",
            AppTheme.DEFAULT to "Default"
        )
        
        val sortedThemes = themes.sortedByDescending { favoriteThemes.contains(it.first.name) }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
        ) {
            items(sortedThemes) { (appTheme, name) ->
                val isFavorite = favoriteThemes.contains(appTheme.name)
                
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { 
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        viewModel.setAutoThemeEnabled(false) // Disable auto switch if picked manually
                        viewModel.switchTheme(appTheme) 
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .size(100.dp, 160.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                2.dp, 
                                if (theme == appTheme) MaterialTheme.colorScheme.primary else Color.Transparent, 
                                RoundedCornerShape(12.dp)
                            )
                    ) {
                        // thumbnail preview
                        when (appTheme) {
                            AppTheme.NEON_SNOWFLAKES -> NeonSnowflakesBackground(isStatic = true)
                            AppTheme.NEON_CHERRY_BLOSSOM -> NeonCherryBlossomBackground(isStatic = true)
                            AppTheme.NEON_CONFETTI -> NeonConfettiBackground(isStatic = true)
                            AppTheme.NEON_MOON -> NeonMoonBackground()
                            AppTheme.NEON_ROOM_FOG -> NeonRoomFogBackground()
                            AppTheme.DEFAULT -> ElegantDarkBackground()
                        }
                        
                        // Favorite toggle
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = "Favorite",
                            tint = if (isFavorite) Color.Yellow else Color.White.copy(alpha=0.6f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .clickable { viewModel.toggleFavoriteTheme(appTheme.name) }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (theme == appTheme) FontWeight.Bold else FontWeight.Normal,
                        color = if (theme == appTheme) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        
        Spacer(Modifier.height(32.dp))
        var showImportDialog by remember { mutableStateOf(false) }

        if (showImportDialog) {
            var importCode by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showImportDialog = false },
                title = { Text("Import Theme") },
                text = {
                    Column {
                        Text("Paste a theme code to apply it.", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = importCode,
                            onValueChange = { importCode = it },
                            label = { Text("KuoteX Theme Code") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { 
                        viewModel.importTheme(importCode)
                        showImportDialog = false 
                    }) {
                        Text("Import")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showImportDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { 
                    viewModel.resetTheme() 
                }
            ) {
                Text("Reset to Default", color = MaterialTheme.colorScheme.error)
            }
            
            Row {
                IconButton(onClick = { showImportDialog = true }) {
                    Icon(androidx.compose.material.icons.Icons.Filled.Download, contentDescription = "Import Theme")
                }
                Button(
                    onClick = {
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, "KuoteX Theme Code: ${theme.name}-${customPrimary ?: "def"}-${customSecondary ?: "def"}")
                        }
                        context.startActivity(android.content.Intent.createChooser(intent, "Export Theme Layout"))
                    }
                ) {
                    Icon(androidx.compose.material.icons.Icons.Filled.Share, contentDescription = "Export")
                    Spacer(Modifier.width(8.dp))
                    Text("Export Theme")
                }
            }
        }
        
        Spacer(Modifier.height(48.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun GroupAdminScreen(viewModel: AppViewModel, chatId: String, navController: NavController) {
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val chat = chats.find { it.id == chatId } ?: return
    
    val members by viewModel.getGroupMembers(chatId).collectAsState(initial = emptyList())
    var groupName by remember { mutableStateOf(chat.title) }

    var selectedBotMember by remember { mutableStateOf<GroupMember?>(null) }
    
    if (selectedBotMember != null) {
        var canRead by remember { mutableStateOf(selectedBotMember!!.canReadMessages) }
        var canSend by remember { mutableStateOf(selectedBotMember!!.canSendMessages) }
        
        AlertDialog(
            onDismissRequest = { selectedBotMember = null },
            title = { Text("Bot Permissions") },
            text = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = canRead, onCheckedChange = { canRead = it })
                        Text("Can Read Messages")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = canSend, onCheckedChange = { canSend = it })
                        Text("Can Send Messages")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateBotPermissions(chatId, selectedBotMember!!.userId, canRead, canSend)
                    selectedBotMember = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { selectedBotMember = null }) { Text("Cancel") }
            }
        )
    }

    var showAddBotDialog by remember { mutableStateOf(false) }
    if (showAddBotDialog) {
        val availableBots = BotRegistry.getAllBots()
        AlertDialog(
            onDismissRequest = { showAddBotDialog = false },
            title = { Text("Add Bot") },
            text = {
                LazyColumn {
                    items(availableBots) { bot ->
                        val customBot = bot as? com.example.ui.botapi.CustomBot
                        val canJoinGroups = customBot?.allowGroups != false
                        ListItem(
                            headlineContent = { Text(bot.name) },
                            supportingContent = if (!canJoinGroups) {
                                { Text("Добавление в группы запрещено в Bot Settings", color = Color(0xFFD96459), fontSize = 12.sp) }
                            } else null,
                            modifier = Modifier.clickable(enabled = canJoinGroups) {
                                viewModel.addGroupMember(
                                    chatId = chatId,
                                    userId = bot.id,
                                    userName = bot.name,
                                    isAdmin = false
                                )
                                showAddBotDialog = false
                            }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddBotDialog = false }) { Text("Close") } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Group Admin: ${chat.title}") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                .padding(16.dp)
        ) {
            Text("Group Configuration", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = groupName,
                onValueChange = { groupName = it },
                label = { Text("Group Name") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = { /* Update group settings in db */ }, modifier = Modifier.align(Alignment.End)) {
                Text("Save Settings")
            }
            
            Spacer(Modifier.height(24.dp))
            Text("Group Members", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            Button(onClick = {
                showAddBotDialog = true
            }, modifier = Modifier.align(Alignment.End)) {
                Text("Add Bot to Group")
            }
            Spacer(Modifier.height(16.dp))
            LazyColumn {
                items(members) { member ->
                    val isBot = member.userId.startsWith("b") || BotRegistry.getBot(member.userId) != null
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha=0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(member.userName, style = MaterialTheme.typography.bodyLarge)
                                if (member.isAdmin) {
                                    Text("Admin", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                if (isBot) {
                                    Text("Bot", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                }
                            }
                            if (isBot) {
                                TextButton(onClick = { selectedBotMember = member }) {
                                    Text("Permissions")
                                }
                            } else {
                                TextButton(onClick = { viewModel.updateAdminStatus(chatId, member.userId, !member.isAdmin) }) {
                                    Text(if (member.isAdmin) "Revoke Admin" else "Make Admin")
                                }
                            }
                            TextButton(onClick = { viewModel.removeGroupMember(chatId, member.userId) }) {
                                Text("Kick", color = Color.Red)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(viewModel: AppViewModel, navController: NavController) {
    val context = LocalContext.current
    val owner by viewModel.signedInUid.collectAsStateWithLifecycle()
    val dbContacts by viewModel.contacts.collectAsStateWithLifecycle()
    var searchQuery by rememberSaveable(owner) { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var requestSearch by remember { mutableStateOf(false) }
    var ascending by rememberSaveable { mutableStateOf(true) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showCreateChannelDialog by remember { mutableStateOf(false) }
    var showSecretPicker by remember(owner) { mutableStateOf(false) }
    var showQrScanner by remember(owner) { mutableStateOf(false) }
    var showAddContactDialog by rememberSaveable(owner) { mutableStateOf(false) }
    var peer by remember(owner) { mutableStateOf<UserAccount?>(null) }
    var phoneContact by remember(owner) { mutableStateOf<Contact?>(null) }
    var importing by remember(owner) { mutableStateOf(false) }

    val notify: (String) -> Unit = { message ->
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
    }
    val readContacts = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            importing = true
            viewModel.syncDeviceContactsFromPhone(context.applicationContext) { count ->
                importing = false
                notify(when (count) {
                    -1 -> "Не удалось импортировать контакты"
                    0 -> "Новых контактов нет"
                    else -> "Добавлено контактов: $count"
                })
            }
        } else {
            notify("Без доступа к контактам можно искать по имени и @username")
        }
    }

    LaunchedEffect(requestSearch) {
        if (requestSearch) {
            withFrameNanos { }
            searchFocus.requestFocus()
            keyboard?.show()
            requestSearch = false
        }
    }

    // Only explicit name/handle queries reach the public directory. Phone matching stays local.
    val query = searchQuery.trim()
    val directoryQuery = query.takeIf { it.any(Char::isLetter) }.orEmpty()
    val directory = key(owner, directoryQuery) {
        if (directoryQuery.isEmpty()) {
            com.example.data.DirectoryPage()
        } else {
            val flow = remember { com.example.data.FirestoreUserDirectory.search(directoryQuery) }
            val page by flow.collectAsStateWithLifecycle(
                initialValue = com.example.data.DirectoryPage(status = DirectoryStatus.LOADING)
            )
            page
        }
    }
    val matches = remember(directory.users, owner) { directory.users.filterNot { it.id == owner }.associateBy { it.id } }
    val savedIds = remember(dbContacts) { dbContacts.filter { it.isRegistered }.mapTo(mutableSetOf()) { it.id } }
    val unsaved = remember(matches, savedIds) { matches.values.filterNot { it.id in savedIds } }
    val contacts = remember(dbContacts, matches, query, ascending, owner) {
        val digits = if (directoryQuery.isEmpty()) query.filter(Char::isDigit) else ""
        dbContacts.filter { contact ->
            contact.id != owner && (
                contact.name.contains(query, ignoreCase = true) ||
                    (contact.isRegistered && contact.id in matches) ||
                    (digits.isNotEmpty() && contact.phoneNumber?.filter(Char::isDigit)?.contains(digits) == true)
                )
        }.sortedBy { it.name.lowercase() }.let { if (ascending) it else it.asReversed() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Контакты") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    IconButton(onClick = { showQrScanner = true }) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = "Сканировать QR-код")
                    }
                    IconButton(onClick = { ascending = !ascending }) {
                        Icon(Icons.Filled.Sort, contentDescription = if (ascending) "Сортировать от Я до А" else "Сортировать от А до Я")
                    }
                }
            )
        },
        floatingActionButton = {
            if (query.isEmpty()) {
                FloatingActionButton(onClick = { showAddContactDialog = true }, shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                    Icon(Icons.Filled.PersonAdd, "Новый контакт")
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it.take(128) },
                placeholder = { Text("Имя, @username или номер", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Filled.Close, "Очистить поиск") }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(searchFocus),
                colors = kuoteXSearchColors(),
                shape = CircleShape,
                singleLine = true
            )
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(query, ascending) { listState.scrollToItem(0) }
            LazyColumn(
                state = listState, modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                if (query.isEmpty()) {
                    item {
                        Column(
                            Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        ) {
                            ContactAction(Icons.Filled.PersonAdd, "Новый контакт") { showAddContactDialog = true }
                            ContactAction(Icons.Filled.Lock, "Новый секретный чат") { showSecretPicker = true }
                            ContactAction(Icons.Filled.Group, "Создать группу") { showCreateGroupDialog = true }
                            ContactAction(Icons.Filled.Campaign, "Создать канал") { showCreateChannelDialog = true }
                            ContactAction(
                                Icons.Filled.Contacts,
                                if (importing) "Импортируем контакты…" else "Импортировать с телефона",
                                detail = "Номера останутся на устройстве",
                                enabled = !importing
                            ) { readContacts.launch(android.Manifest.permission.READ_CONTACTS) }
                        }
                    }
                }
                if (contacts.isNotEmpty()) {
                    item { ContactSectionTitle("Мои контакты · " + if (ascending) "А–Я" else "Я–А") }
                    itemsIndexed(contacts, key = { _, contact -> "saved_${contact.id}" }) { index, contact ->
                        val letter = contact.name.firstOrNull()?.uppercaseChar() ?: '#'
                        val previous = contacts.getOrNull(index - 1)?.name?.firstOrNull()?.uppercaseChar()
                        ContactRowItem(
                            name = contact.name,
                            peerId = contact.id.takeIf { contact.isRegistered },
                            subtitle = matches[contact.id]?.username ?: contact.phoneNumber?.takeIf { it.isNotBlank() }
                                ?: if (contact.isRegistered) "KuoteX" else "В телефоне",
                            letter = if (letter != previous) letter.toString() else "",
                            onClick = {
                                focus.clearFocus()
                                if (contact.isRegistered) {
                                    viewModel.openChatByUid(contact.id, notify) { navController.navigateSafe("chat/$it") }
                                } else phoneContact = contact
                            }
                        )
                    }
                }
                if (unsaved.isNotEmpty()) {
                    item { ContactSectionTitle("Пользователи KuoteX") }
                    items(unsaved, key = { "directory_${it.id}" }) { user ->
                        ContactRowItem(
                            name = user.displayName, peerId = user.id, subtitle = user.username, add = true,
                            onClick = { focus.clearFocus(); peer = user }
                        )
                    }
                }
                val status = when {
                    query.isBlank() && contacts.isEmpty() -> "Найдите собеседника по имени или @username"
                    directory.status == DirectoryStatus.LOADING -> "Ищем пользователей…"
                    directory.status == DirectoryStatus.UNAVAILABLE -> "Поиск в KuoteX сейчас недоступен"
                    directory.status == DirectoryStatus.CACHED -> "Показаны сохранённые результаты. Ждём подключения…"
                    contacts.isEmpty() && unsaved.isEmpty() && directoryQuery.isBlank() ->
                        "Номер можно искать только в своих контактах. Для поиска в KuoteX введите имя или @username."
                    contacts.isEmpty() && unsaved.isEmpty() -> "Никого не найдено"
                    else -> null
                }
                if (status != null) item {
                    Text(status, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (showCreateGroupDialog) {
        CreateChatDialog(
            isGroup = true,
            onDismiss = { showCreateGroupDialog = false },
            onCreate = { name, desc, photo, isPrivate, linkOrUsername ->
                viewModel.createChat(name, desc, photo, isPrivate, linkOrUsername, true, false)
                showCreateGroupDialog = false
                navController.popBackStack()
            }
        )
    }
    if (showCreateChannelDialog) {
        CreateChatDialog(
            isGroup = false,
            onDismiss = { showCreateChannelDialog = false },
            onCreate = { name, desc, photo, isPrivate, linkOrUsername ->
                viewModel.createChat(name, desc, photo, isPrivate, linkOrUsername, false, true)
                showCreateChannelDialog = false
                navController.popBackStack()
            }
        )
    }

    if (showQrScanner) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showQrScanner = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                com.example.ui.qr.QrCodeScannerView(
                    viewModel = viewModel,
                    modifier = Modifier.fillMaxSize(),
                    onContactAdded = {
                        showQrScanner = false
                    },
                    onCloseScanner = {
                        showQrScanner = false
                    }
                )
            }
        }
    }

    if (showSecretPicker) {
        com.example.ui.secret.SecretChatPicker(viewModel, navController, onDismiss = { showSecretPicker = false })
    }

    peer?.let { user ->
        com.example.ui.contacts.PeerContactSheet(
            viewModel = viewModel,
            peerId = user.id,
            displayName = user.displayName,
            onDismiss = { peer = null }
        )
    }

    phoneContact?.let { local ->
        AlertDialog(
            onDismissRequest = { phoneContact = null },
            title = { Text(local.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    androidx.compose.foundation.text.selection.SelectionContainer { Text(local.phoneNumber.orEmpty()) }
                    if (local.note.isNotBlank()) {
                        Text("Личная заметка", style = MaterialTheme.typography.labelMedium)
                        Text(local.note)
                    }
                    Text("Чтобы начать чат, найдите профиль по имени или @username.")
                }
            },
            confirmButton = {
                TextButton(onClick = { phoneContact = null; searchQuery = ""; requestSearch = true }) {
                    Text("Найти в KuoteX")
                }
            },
            dismissButton = { TextButton(onClick = { phoneContact = null }) { Text("Закрыть") } }
        )
    }

    if (showAddContactDialog) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showAddContactDialog = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            com.example.ui.contacts.NewContactScreen(
                viewModel = viewModel,
                onDismiss = { showAddContactDialog = false },
                onSearch = {
                    showAddContactDialog = false
                    searchQuery = ""
                    requestSearch = true
                },
                onContactCreated = { contact ->
                    searchQuery = ""
                    notify("${contact.name} теперь в списке ваших контактов")
                }
            )
        }
    }
}

@Composable
private fun ContactAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ContactSectionTitle(title: String) {
    Text(title, Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun ContactRowItem(
    name: String,
    peerId: String?,
    subtitle: String,
    letter: String = "",
    add: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(letter, Modifier.width(28.dp), color = MaterialTheme.colorScheme.primary)
        val avatar = peerId?.let {
        com.example.ui.contacts.rememberContactPhoto(it) ?: rememberAccountPhotos(it, thumbnail = true).firstOrNull()
    }
        Box(Modifier.size(48.dp).clip(CircleShape)) {
            ProfileInitials(name, Modifier.fillMaxSize())
            if (avatar != null) AsyncImage(
                model = avatar, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (add) Icon(Icons.Filled.PersonAdd, "Добавить в контакты", tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun CreateChatDialog(
    isGroup: Boolean,
    onDismiss: () -> Unit,
    onCreate: (name: String, description: String, photoUri: String, isPrivate: Boolean, usernameOrLink: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf("") }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) photoUri = uri.toString() }
    val pickPhoto = {
        picker.launch(androidx.activity.result.PickVisualMediaRequest(
            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    var isPrivate by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var usernameError by remember { mutableStateOf<String?>(null) }
    var generatedLink by remember { mutableStateOf("https://t.me/joinchat/${java.util.UUID.randomUUID().toString().take(8)}") }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isGroup) "Create Group" else "Create Channel") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    if (photoUri.isEmpty()) {
                        IconButton(
                            onClick = { pickPhoto() },
                            modifier = Modifier.size(80.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = "Select Photo", tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    } else {
                        coil.compose.AsyncImage(
                            model = photoUri,
                            contentDescription = "Selected Photo",
                            modifier = Modifier.size(80.dp).clip(CircleShape).clickable { pickPhoto() },
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                        )
                    }
                }
                
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
                
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    maxLines = 3
                )
                
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                    Text("Private ${if(isGroup) "Group" else "Channel"}", modifier = Modifier.weight(1f))
                    Switch(checked = isPrivate, onCheckedChange = { 
                        isPrivate = it
                        if (it) generatedLink = "https://t.me/joinchat/${java.util.UUID.randomUUID().toString().take(8)}"
                    })
                }
                
                if (isPrivate) {
                    OutlinedTextField(
                        value = generatedLink,
                        onValueChange = {},
                        label = { Text("Invite Link") },
                        modifier = Modifier.fillMaxWidth(),
                        readOnly = true
                    )
                    Text("People can only join via this link.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    OutlinedTextField(
                        value = username,
                        onValueChange = {
                            username = it
                            if (it.length < 5 && it.isNotEmpty()) {
                                usernameError = "Username must be at least 5 characters"
                            } else if (!it.matches(Regex("^[a-zA-Z0-9_]+$")) && it.isNotEmpty()) {
                                usernameError = "Invalid characters"
                            } else if (it == "admin" || it == "system") {
                                usernameError = "Username is already taken"
                            } else {
                                usernameError = null
                            }
                        },
                        label = { Text("@username") },
                        modifier = Modifier.fillMaxWidth(),
                        isError = usernameError != null,
                        supportingText = { usernameError?.let { Text(it) } }
                    )
                    Text("Public ${if(isGroup) "groups" else "channels"} can be found in search.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val linkOrUsername = if (isPrivate) generatedLink else username
                    onCreate(name, description, photoUri, isPrivate, linkOrUsername)
                    onDismiss()
                },
                enabled = name.isNotBlank() && (isPrivate || (username.isNotBlank() && usernameError == null))
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
@Composable
fun AccountDrawerContent(viewModel: AppViewModel, onCloseDrawer: () -> Unit, navController: NavController, onCreateGroupClick: () -> Unit, onCreateChannelClick: () -> Unit, onCreateSecretChatClick: () -> Unit) {
    val accounts by viewModel.accounts.collectAsState()
    val activeAccount = LocalActiveAccount.current
    var isAccountsExpanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    onClick = { isAccountsExpanded = !isAccountsExpanded },
                    onClickLabel = if (isAccountsExpanded) "Свернуть список аккаунтов" else "Развернуть список аккаунтов"
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = "Активный профиль: ${activeAccount?.displayName ?: ""}, ${activeAccount?.username ?: ""}. " +
                            if (isAccountsExpanded) "Список аккаунтов развернут" else "Нажмите чтобы развернуть список аккаунтов"
                    role = Role.Button
                }
                .padding(16.dp)
                .padding(top = 24.dp)
        ) {
            AnimatedContent(
                targetState = activeAccount,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(400)) + slideInVertically(animationSpec = tween(400)) { height -> height })
                        .togetherWith(fadeOut(animationSpec = tween(400)) + slideOutVertically(animationSpec = tween(400)) { height -> -height })
                },
                label = "account_header_transition"
            ) { account ->
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        val avatar = account?.let { rememberAccountPhotos(it.id, it.profilePicUrl, thumbnail = true).firstOrNull() }
                        if (avatar == null) ProfileInitials(account?.displayName.orEmpty(), Modifier.size(64.dp).clip(CircleShape))
                        else AsyncImage(
                            model = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                                .data(avatar)
                                .size(192)
                                .crossfade(120)
                                .build(),
                            contentDescription = "Фото профиля ${account?.displayName ?: ""}",
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(account?.displayName ?: "", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(account?.username ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Box(modifier = Modifier.align(Alignment.TopEnd).padding(top = 20.dp)) {
                Icon(
                    if (isAccountsExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))

        LazyColumn(modifier = Modifier.weight(1f)) {
            item {
                AnimatedVisibility(
                    visible = isAccountsExpanded,
                    enter = expandVertically(animationSpec = tween(300)) + fadeIn(animationSpec = tween(300)),
                    exit = shrinkVertically(animationSpec = tween(300)) + fadeOut(animationSpec = tween(300))
                ) {
                    Column {
                        accounts.forEach { account ->
                            NavigationDrawerItem(
                                label = { 
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                    val photo = com.example.data.AvatarStorageManager.getAvatar(LocalContext.current,
                                        com.example.data.EntityType.ACCOUNT, account.id, account.profilePicUrl)
                                    if (photo.isBlank()) ProfileInitials(account.displayName, Modifier.size(32.dp).clip(CircleShape))
                                    else AsyncImage(
                                        model = photo,
                                            contentDescription = null,
                                            modifier = Modifier.size(32.dp).clip(CircleShape).background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant),
                                            contentScale = ContentScale.Crop
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Text(account.displayName, fontWeight = if(account.isActive) FontWeight.Bold else FontWeight.Normal)
                                    }
                                },
                                selected = account.isActive,
                                onClick = {
                                    viewModel.switchAccount(account.id)
                                    isAccountsExpanded = false
                                    onCloseDrawer()
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                        if (accounts.size < 5) {
                            NavigationDrawerItem(
                                icon = { Icon(Icons.Filled.Add, "Add Account") },
                                label = { Text("Добавить аккаунт") },
                                selected = false,
                                onClick = { 
                                    viewModel.startAddAccount()
                                    onCloseDrawer() 
                                }
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    }
                }
            }

            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Filled.Person, "Profile") },
                    label = { Text("Мой профиль") },
                    selected = false,
                    onClick = { 
                        navController.navigateToTopLevel("my_profile")
                        onCloseDrawer() 
                    }
                )
            }
            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Filled.SmartToy, "Discover Bots") },
                    label = { Text("Каталог ботов") },
                    selected = false,
                    onClick = { 
                        navController.navigateToTopLevel("discover_bots")
                        onCloseDrawer() 
                    }
                )
            }
            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Filled.Group, "New Group") },
                    label = { Text("Создать группу") },
                    selected = false,
                    onClick = { onCreateGroupClick(); onCloseDrawer() }
                )
            }
            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Filled.Lock, null) },
                    label = { Text("Новый секретный чат") },
                    selected = false,
                    onClick = { onCreateSecretChatClick(); onCloseDrawer() }
                )
            }
            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Filled.PersonOutline, "Contacts") },
                    label = { Text("Контакты") },
                    selected = false,
                    onClick = { navController.navigateToTopLevel("contacts"); onCloseDrawer() }
                )
            }
            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Filled.Call, "Calls") },
                    label = { Text("Звонки") },
                    selected = false,
                    onClick = { navController.navigateToTopLevel("calls"); onCloseDrawer() }
                )
            }
            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Filled.Bookmark, "Saved Messages") },
                    label = { Text("Избранное") },
                    selected = false,
                    onClick = { onCloseDrawer() }
                )
            }
            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Filled.Folder, "Папки с чатами") },
                    label = { Text("Папки с чатами") },
                    selected = false,
                    onClick = { 
                        navController.navigate(AppDestinations.SETTINGS_FOLDERS)
                        onCloseDrawer() 
                    }
                )
            }
            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Filled.Settings, "Settings") },
                    label = { Text("Настройки") },
                    selected = false,
                    onClick = { 
                        navController.navigateToTopLevel("settings")
                        onCloseDrawer() 
                    }
                )
            }
            item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)) }
            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Filled.PersonAdd, "Invite Friends") },
                    label = { Text("Пригласить друзей") },
                    selected = false,
                    onClick = { onCloseDrawer() }
                )
            }
            item {
                NavigationDrawerItem(
                    icon = { Icon(Icons.Filled.Help, "KuoteX Features") },
                    label = { Text("Возможности KuoteX") },
                    selected = false,
                    onClick = { onCloseDrawer() }
                )
            }
            item {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                )
            }
            item {
                Text(
                    text = "Админ - панель",
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFFB300)
                )
            }
            item {
                AdminPanelStarsButton(
                    onClick = {
                        navController.navigateToTopLevel("settings/developer_stats")
                        onCloseDrawer()
                    }
                )
            }
        }
    }
}

@Composable
fun AdminPanelStarsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "admin_stars_shimmer")

    // Shimmer offset for light sweep
    val shimmerTranslate by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_sweep"
    )

    // Pulsing glow alpha for border and background
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_alpha"
    )

    // Star icon subtle breathing scale & rotation
    val iconScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "icon_scale"
    )

    val iconRotation by infiniteTransition.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "icon_rotation"
    )

    // Telegram Stars gold/amber radiant palette
    val starsPrimaryGold = Color(0xFFFFB300)
    val starsBrightAmber = Color(0xFFFFD54F)
    val starsDeepOrange = Color(0xFFFF6D00)
    val starsGlowYellow = Color(0xFFFFF59D)

    // Shimmer gradient brush
    val shimmerBrush = Brush.linearGradient(
        colors = listOf(
            starsDeepOrange.copy(alpha = 0.12f * glowAlpha),
            starsPrimaryGold.copy(alpha = 0.28f * glowAlpha),
            starsGlowYellow.copy(alpha = 0.65f * glowAlpha),
            starsPrimaryGold.copy(alpha = 0.28f * glowAlpha),
            starsDeepOrange.copy(alpha = 0.12f * glowAlpha)
        ),
        start = Offset(shimmerTranslate * 350f, 0f),
        end = Offset((shimmerTranslate + 1f) * 350f, 140f)
    )

    val borderGradient = Brush.horizontalGradient(
        listOf(
            starsDeepOrange.copy(alpha = 0.5f * glowAlpha),
            starsBrightAmber.copy(alpha = 0.95f * glowAlpha),
            starsGlowYellow.copy(alpha = 0.75f * glowAlpha),
            starsPrimaryGold.copy(alpha = 0.5f * glowAlpha)
        )
    )

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF221708).copy(alpha = 0.9f),
        border = BorderStroke(1.5.dp, borderGradient),
        shadowElevation = (4.dp * glowAlpha)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(shimmerBrush)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Shimmering Golden Star & Shield Badge
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    starsBrightAmber.copy(alpha = 0.45f),
                                    starsDeepOrange.copy(alpha = 0.2f)
                                )
                            )
                        )
                        .border(1.dp, starsBrightAmber.copy(alpha = glowAlpha), CircleShape)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                            rotationZ = iconRotation
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Stars,
                        contentDescription = "Admin Stars",
                        tint = starsBrightAmber,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Админ - панель",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFFE082)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        // Glowing Star Badge
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = starsDeepOrange.copy(alpha = 0.35f),
                            border = BorderStroke(0.5.dp, starsBrightAmber.copy(alpha = glowAlpha))
                        ) {
                            Text(
                                text = "★ DEV",
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = starsBrightAmber,
                                fontSize = 10.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Управление, телеметрия и диагностика",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFECB3).copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }

                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = starsBrightAmber.copy(alpha = 0.8f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun ArchivedChatsScreen(viewModel: AppViewModel, navController: NavController) {
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val typingChats by viewModel.typingChats.collectAsState()
    val archivedChats = chats.filter { it.isArchived && !it.isBlocked }

    var showMenu by remember { mutableStateOf(false) }
    var showFAQ by remember { mutableStateOf(false) }

    if (showFAQ) {
        AlertDialog(
            onDismissRequest = { showFAQ = false },
            title = { Text("How does the Archive work?") },
            text = { 
                Text("Archived chats stay hidden from the main list. If a new message arrives in an archived chat with notifications enabled, it will be unarchived. If notifications are disabled, it remains in the archive.") 
            },
            confirmButton = {
                TextButton(onClick = { showFAQ = false }) { Text("OK") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Archived Chats") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Settings")
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Archive Settings") },
                                onClick = { 
                                    showMenu = false
                                    navController.navigate("archive_settings")
                                },
                                leadingIcon = {
                                    Icon(Icons.Filled.Settings, contentDescription = null)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("FAQ") },
                                onClick = { 
                                    showMenu = false
                                    showFAQ = true
                                },
                                leadingIcon = {
                                    Icon(Icons.Filled.Help, contentDescription = null)
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 8.dp)
        ) {
            items(archivedChats, key = { it.id }) { chat ->
                SwipeableChatListItem(
                    chat = chat, 
                    isTyping = typingChats.contains(chat.id),
                    viewModel = viewModel,
                    onClick = { navController.navigateSafe("chat/${chat.id}") },
                    onAvatarClick = { navController.navigate("profile/${chat.id}") }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun ArchiveSettingsScreen(navController: NavController) {
    var alwaysKeepInArchive by remember { mutableStateOf(false) }
    var autoArchive by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Archive Settings") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "Chats with enabled notifications",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Always keep in archive", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = alwaysKeepInArchive,
                        onCheckedChange = { alwaysKeepInArchive = it }
                    )
                }
                Text(
                    "Keep chats in the archive, even if they have notifications enabled and a new message arrives.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 24.dp)
                )
                
                Text(
                    "New chats with strangers",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Automatically archive", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = autoArchive,
                        onCheckedChange = { autoArchive = it }
                    )
                }
                Text(
                    "Automatically mute new chats, groups, and channels from non-contacts and move them to the archive.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun FolderMenuActionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String? = null,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val contentColor = if (isDestructive) Color(0xFFF44336) else MaterialTheme.colorScheme.onSurface
    val iconColor = if (isDestructive) Color(0xFFF44336) else MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(iconColor.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = contentColor
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isDestructive) Color(0xFFF44336).copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

