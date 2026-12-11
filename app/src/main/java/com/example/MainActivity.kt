package com.example

import android.os.Bundle
import com.example.data.dataStore
import com.example.data.UserPreferencesRepository
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.data.AppDatabase
import com.example.data.MessengerRepository
import com.example.ui.AppViewModel
import com.example.ui.MainAppNavigation
import com.example.ui.theme.KuoteXTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.Manifest
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import android.util.Log
import android.widget.Toast
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.example.ui.ConnectionStatus
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.animation.core.animateFloat
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by inject()
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val startupPrewarmDeferred = kotlinx.coroutines.CompletableDeferred<Unit>()
    private val setOnlineRunnable = Runnable {
        if (startupPrewarmDeferred.isCompleted) {
            viewModel.setConnectionStatus(ConnectionStatus.ONLINE)
        }
    }

    // Ask for POST_NOTIFICATIONS permission
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            Log.d("FCM", "Notification permission granted")
            fetchFCMToken()
        } else {
            Log.d("FCM", "Notification permission denied")
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                fetchFCMToken()
            } else {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            fetchFCMToken()
        }
    }

    private fun fetchFCMToken() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                if (com.google.firebase.FirebaseApp.getApps(applicationContext).isEmpty()) {
                    return@launch
                }
                val messaging = FirebaseMessaging.getInstance()
                messaging.isAutoInitEnabled = false
                messaging.token.addOnCompleteListener { task ->
                    if (!task.isSuccessful) {
                        val ex = task.exception
                        val errorMsg = ex?.message ?: "Unknown error"
                        if (errorMsg.contains("TOO_MANY_REGISTRATIONS", ignoreCase = true)) {
                            Log.w("FCM", "FCM: Too many app registrations on device/emulator, skipping push token sync: $errorMsg")
                        } else if (errorMsg.contains("SERVICE_NOT_AVAILABLE", ignoreCase = true)) {
                            Log.w("FCM", "FCM: Google Play Services unavailable for push tokens: $errorMsg")
                        } else {
                            Log.w("FCM", "FCM token retrieval notice: $errorMsg")
                        }
                        return@addOnCompleteListener
                    }
                    val token = task.result
                    Log.d("FCM", "FCM Token acquired successfully: $token")
                }
            } catch (e: Throwable) {
                Log.w("FCM", "Safe FCM token retrieval catch: ${e.message}")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        val darkBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(
            statusBarStyle = darkBarStyle,
            navigationBarStyle = darkBarStyle
        )
        com.example.utils.CrashReporter.init(this)
        com.example.utils.CrashReporter.logLifecycleEvent("onCreate")

        val pendingChatId = intent?.getStringExtra("OPEN_CHAT_ID")
        val pendingStreamHostId = intent?.getStringExtra("OPEN_STREAM_HOST_ID")
        val launchIntent = intent
        val appCtx = applicationContext

        try {
            setContent {
                var isStartupWarm by androidx.compose.runtime.remember { mutableStateOf(false) }
                var splashState by androidx.compose.runtime.remember {
                    mutableStateOf(com.example.ui.SplashTransitionState.ACTIVE)
                }
                var batteryLevel by androidx.compose.runtime.remember { mutableFloatStateOf(100f) }

                LaunchedEffect(Unit) {
                    // Let Frame 1 and WindowManager sync settle immediately so SurfaceSyncGroup never times out
                    androidx.compose.runtime.withFrameNanos { }
                    androidx.compose.runtime.withFrameNanos { }
                    val prewarmedBattery = try {
                        withContext(Dispatchers.IO) {
                            (application as? KuoteXApplication)?.backgroundPrewarmDone?.await()
                            try {
                                com.example.config.configureAppCheck(appCtx, launchIntent)
                                val koin = org.koin.core.context.GlobalContext.get()
                                koin.get<UserPreferencesRepository>()
                                koin.get<MessengerRepository>()
                                koin.get<com.example.ui.rating.UserRatingDao>()
                                koin.get<com.example.data.repository.AuthRepository>()
                                koin.get<com.example.data.repository.UserDataRepository>()
                                koin.get<com.google.firebase.firestore.FirebaseFirestore>()
                                koin.get<com.example.webrtc.CallManager>()
                                com.example.di.Injector.get().themeEngine
                                com.example.di.Injector.get().messengerSandbox
                                val db = com.example.di.Injector.get().database
                                com.example.ui.botapi.BotRegistry.initAndAwait(db.botDao())
                                com.example.ui.components.LuxuryWallpaperCache.prewarm(appCtx)
                                // Pre-construct Koin-injected AppViewModel off the main thread
                                viewModel.hashCode()
                            } catch (t: Throwable) {
                                Log.w("MainActivity", "Koin IO prewarm notice: ${t.message}")
                            }
                            com.example.auth.FirebaseAuthManager.getAuth()
                            runCatching {
                                val batteryStatus: Intent? = IntentFilter(Intent.ACTION_BATTERY_CHANGED).let { ifilter ->
                                    appCtx.registerReceiver(null, ifilter)
                                }
                                val level: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                                val scale: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                                if (level != -1 && scale != -1) level * 100f / scale.toFloat() else null
                            }.getOrNull()
                        }
                    } finally {
                        if (!startupPrewarmDeferred.isCompleted) {
                            startupPrewarmDeferred.complete(Unit)
                        }
                    }
                    if (prewarmedBattery != null) {
                        batteryLevel = prewarmedBattery
                    }
                    isStartupWarm = true
                }

                LaunchedEffect(isStartupWarm, splashState) {
                    if (isStartupWarm && splashState == com.example.ui.SplashTransitionState.DISMISSED) {
                        // Wait until any Credential Manager sign-in sheet finishes so permission dialog never cancels Google Sign-In
                        while (com.example.auth.FirebaseAuthManager.isCredentialFlowActive.value) {
                            kotlinx.coroutines.delay(250)
                        }
                        kotlinx.coroutines.delay(500)
                        if (!isFinishing && !isDestroyed && !com.example.auth.FirebaseAuthManager.isCredentialFlowActive.value) {
                            askNotificationPermission()
                        }
                    }
                }

                LaunchedEffect(splashState, isStartupWarm) {
                    if (splashState == com.example.ui.SplashTransitionState.TRANSITIONING && isStartupWarm) {
                        kotlinx.coroutines.delay(300)
                        splashState = com.example.ui.SplashTransitionState.DISMISSED
                    }
                }

                val activeViewModel = if (isStartupWarm) viewModel else null
                val primaryColorLong = activeViewModel?.customPrimaryColor?.collectAsState()?.value
                val secondaryColorLong = activeViewModel?.customSecondaryColor?.collectAsState()?.value
                val themeOpacity = activeViewModel?.themeOpacity?.collectAsState()?.value ?: 1f
                val primary = if (primaryColorLong != null && primaryColorLong != 0L) Color(primaryColorLong.toULong()) else null
                val secondary = if (secondaryColorLong != null && secondaryColorLong != 0L) Color(secondaryColorLong.toULong()) else null

                val isDarkThemeEnabled = activeViewModel?.isDarkThemeEnabled?.collectAsState()?.value ?: true
                val isAutoThemeEnabled = activeViewModel?.isAutoThemeEnabled?.collectAsState()?.value ?: false
                val systemDarkTheme = androidx.compose.foundation.isSystemInDarkTheme()
                val batterySaverEnabled = activeViewModel?.batterySaverEnabled?.collectAsState()?.value ?: false

                val disableNeon = batterySaverEnabled && batteryLevel < 20f
                val finalCustomPrimary = if (disableNeon) null else primary
                val finalCustomSecondary = if (disableNeon) null else secondary

                KuoteXTheme(
                    darkTheme = if (isAutoThemeEnabled) systemDarkTheme else isDarkThemeEnabled,
                    customPrimary = finalCustomPrimary,
                    customSecondary = finalCustomSecondary,
                    themeOpacity = themeOpacity
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = androidx.compose.material3.MaterialTheme.colorScheme.background
                    ) {
                        androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
                            if (activeViewModel != null) {
                                MainAppNavigation(
                                    viewModel = activeViewModel,
                                    externalSplashState = splashState
                                )
                            }
                            if (splashState != com.example.ui.SplashTransitionState.DISMISSED || !isStartupWarm) {
                                SplashOverlayLayer(
                                    isStartupWarm = isStartupWarm,
                                    splashState = splashState,
                                    onSplashStateChange = { splashState = it }
                                )
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            setContent {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Text(
                        text = "CRASH: ${e.stackTraceToString()}",
                        modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState())
                    )
                }
            }
        }

        // Run secondary initialization asynchronously after initial prewarming completes
        lifecycleScope.launch(Dispatchers.IO) {
            startupPrewarmDeferred.await()
            try {
                val lastCrash = com.example.utils.CrashReporter.getLastCrash(appCtx)
                if (lastCrash != null) {
                    Log.e("MainActivity", "Previous crash was detected:\n$lastCrash")
                }

                if (FirebaseApp.getApps(appCtx).isEmpty()) {
                    FirebaseApp.initializeApp(appCtx)
                }
                com.example.analytics.AnalyticsTracker.init(appCtx)
            } catch (e: Exception) {
                Log.w("Firebase", "Async Firebase init: ${e.message}")
            }

            try {
                val db = com.example.di.Injector.get().database
                com.example.ui.botapi.BotRegistry.init(db.botDao())

                com.example.notifications.NotificationHelper.initNotificationChannels(appCtx)

                val workRequest = androidx.work.PeriodicWorkRequestBuilder<com.example.data.MessageSyncWorker>(
                    15, java.util.concurrent.TimeUnit.MINUTES
                ).build()
                androidx.work.WorkManager.getInstance(appCtx).enqueueUniquePeriodicWork(
                    "MessageSync",
                    androidx.work.ExistingPeriodicWorkPolicy.KEEP,
                    workRequest
                )

                val cacheCleanupRequest = androidx.work.PeriodicWorkRequestBuilder<com.example.data.CacheCleanupWorker>(
                    7, java.util.concurrent.TimeUnit.DAYS
                ).build()
                androidx.work.WorkManager.getInstance(appCtx).enqueueUniquePeriodicWork(
                    "CacheCleanup",
                    androidx.work.ExistingPeriodicWorkPolicy.KEEP,
                    cacheCleanupRequest
                )

                if (com.google.firebase.FirebaseApp.getApps(appCtx).isNotEmpty()) {
                    com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                        ?.takeIf { it.isNotBlank() }
                        ?.let { uid ->
                            com.example.ui.PresenceManager.updatePresence(appCtx, uid, true)
                        }
                }
            } catch (e: Exception) {
                Log.w("MainActivity", "Async DB/WorkManager init notice: ${e.message}")
            }

            try {
                val cm = appCtx.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                connectivityManager = cm
                val activeNet = cm?.activeNetwork
                val caps = cm?.getNetworkCapabilities(activeNet)
                val isInitiallyOnline = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

                withContext(Dispatchers.Main) {
                    pendingChatId?.let { viewModel.setPendingOpenChatId(it) }
                    pendingStreamHostId?.let { viewModel.setPendingOpenStreamHostId(it) }
                    viewModel.setConnectionStatus(if (isInitiallyOnline) ConnectionStatus.ONLINE else ConnectionStatus.OFFLINE)
                }

                if (cm != null && networkCallback == null) {
                    val networkRequest = NetworkRequest.Builder()
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .build()

                    val callback = object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            if (startupPrewarmDeferred.isCompleted) {
                                viewModel.setConnectionStatus(ConnectionStatus.CONNECTING)
                            }
                            mainHandler.removeCallbacks(setOnlineRunnable)
                            mainHandler.postDelayed(setOnlineRunnable, 600)
                        }

                        override fun onLost(network: Network) {
                            mainHandler.removeCallbacks(setOnlineRunnable)
                            if (startupPrewarmDeferred.isCompleted) {
                                viewModel.setConnectionStatus(ConnectionStatus.OFFLINE)
                            }
                        }

                        override fun onUnavailable() {
                            mainHandler.removeCallbacks(setOnlineRunnable)
                            if (startupPrewarmDeferred.isCompleted) {
                                viewModel.setConnectionStatus(ConnectionStatus.OFFLINE)
                            }
                        }
                    }
                    networkCallback = callback
                    try {
                        cm.registerNetworkCallback(networkRequest, callback)
                    } catch (e: Exception) {
                        Log.w("MainActivity", "NetworkCallback registration failed: ${e.message}")
                    }
                }
            } catch (e: Exception) {
                Log.w("MainActivity", "Connectivity init notice: ${e.message}")
            }
        }
    }

    override fun onStart() {
        super.onStart()
        com.example.utils.CrashReporter.logLifecycleEvent("onStart")
        com.example.notifications.InAppNotificationManager.setAppForeground(true)
    }

    override fun onResume() {
        super.onResume()
        com.example.utils.CrashReporter.logLifecycleEvent("onResume")
        com.example.notifications.InAppNotificationManager.setAppForeground(true)
    }

    override fun onPause() {
        super.onPause()
        com.example.utils.CrashReporter.logLifecycleEvent("onPause")
    }

    override fun onStop() {
        super.onStop()
        com.example.utils.CrashReporter.logLifecycleEvent("onStop")
        com.example.notifications.InAppNotificationManager.setAppForeground(false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("OPEN_CHAT_ID")?.let { chatId ->
            try {
                viewModel.setPendingOpenChatId(chatId)
            } catch (e: Exception) {
                // Handled safely
            }
        }
        intent.getStringExtra("OPEN_STREAM_HOST_ID")?.let { hostId ->
            try {
                viewModel.setPendingOpenStreamHostId(hostId)
            } catch (e: Exception) {
                // Handled safely
            }
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(setOnlineRunnable)
        val callback = networkCallback
        val cm = connectivityManager
        if (callback != null && cm != null) {
            try {
                cm.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
                // Ignore if already unregistered or unavailable
            }
        }
        networkCallback = null
        connectivityManager = null
        super.onDestroy()
        com.example.utils.CrashReporter.logLifecycleEvent("onDestroy")
    }
}

@Composable
private fun SplashOverlayLayer(
    isStartupWarm: Boolean,
    splashState: com.example.ui.SplashTransitionState,
    onSplashStateChange: (com.example.ui.SplashTransitionState) -> Unit
) {
    val splashTransition = androidx.compose.animation.core.updateTransition(
        targetState = splashState,
        label = "MainActivitySplashTransition"
    )
    val splashAlpha by splashTransition.animateFloat(
        transitionSpec = {
            androidx.compose.animation.core.tween(
                durationMillis = 280,
                easing = androidx.compose.animation.core.FastOutSlowInEasing
            )
        },
        label = "splashAlpha"
    ) { state ->
        if (state == com.example.ui.SplashTransitionState.ACTIVE) 1f else 0f
    }
    val splashExitScale by splashTransition.animateFloat(
        transitionSpec = {
            androidx.compose.animation.core.tween(
                durationMillis = 300,
                easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
            )
        },
        label = "splashExitScale"
    ) { state ->
        if (state == com.example.ui.SplashTransitionState.ACTIVE) 1f else 1.12f
    }

    com.example.ui.SplashScreen(
        splashAlpha = if (isStartupWarm) splashAlpha else 1f,
        exitScale = if (isStartupWarm) splashExitScale else 1f,
        onAnimationReadyToTransition = {
            if (splashState == com.example.ui.SplashTransitionState.ACTIVE) {
                onSplashStateChange(com.example.ui.SplashTransitionState.TRANSITIONING)
            }
        },
        onTransitionComplete = {
            if (isStartupWarm) {
                onSplashStateChange(com.example.ui.SplashTransitionState.DISMISSED)
            }
        }
    )
}
