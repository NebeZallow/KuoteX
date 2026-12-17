package com.example

import android.app.Application
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.example.analytics.FirebaseAnalyticsHelper
import com.example.di.appModule
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * KuoteX Application entry point.
 * Initializes Koin dependency injection and schedules heavy subsystems off the main thread
 * so cold start renders its first frame immediately without SurfaceSyncGroup timeouts.
 */
class KuoteXApplication : Application(), ImageLoaderFactory {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val backgroundPrewarmDone = kotlinx.coroutines.CompletableDeferred<Unit>()

    override fun onCreate() {
        super.onCreate()

        // 1. Initialize Koin Dependency Injection (lazy definitions only)
        try {
            startKoin {
                androidLogger(Level.ERROR)
                androidContext(this@KuoteXApplication)
                modules(appModule)
            }
            Log.i("KuoteXApplication", "Koin initialized with AppModule successfully")
        } catch (e: Exception) {
            Log.w("KuoteXApplication", "Koin start: ${e.message}")
        }

        // 2. Lightweight FirebaseApp & container registration
        initFirebase()
        com.example.data.FirestoreClientProvider.init(this)
        com.example.ui.PresenceManager.install()
        com.example.notifications.InAppNotificationManager.init(this)
        try {
            com.example.di.Injector.init(com.example.di.DefaultAppContainer(this))
        } catch (e: Exception) {
            Log.w("KuoteXApplication", "Injector init: ${e.message}")
        }

        // 3. Offload crypto, SQLCipher native libs, JSON caches, Remote Config, Analytics & WorkManager to IO
        val appContext = applicationContext
        applicationScope.launch {
            try {
                try {
                    com.example.data.CryptoManager.init(appContext)
                    System.loadLibrary("sqlcipher")
                } catch (e: Throwable) {
                    Log.w("KuoteXApplication", "Security subsystems init: ${e.message}")
                }

                try {
                    com.example.ui.channel.ChannelDiscussionFirestoreSync.init(appContext)
                    com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.init(appContext)
                } catch (e: Exception) {
                    Log.w("KuoteXApplication", "Firestore managers init: ${e.message}")
                }

                try {
                    com.example.config.FirebaseRemoteConfigManager.init(appContext)
                } catch (e: Exception) {
                    Log.w("KuoteXApplication", "FirebaseRemoteConfigManager init: ${e.message}")
                }
                try {
                    com.example.ui.botapi.ServerlessWaitlistManager.init(appContext)
                } catch (e: Exception) {
                    Log.w("KuoteXApplication", "ServerlessWaitlistManager init: ${e.message}")
                }
                try {
                    FirebaseAnalyticsHelper.init(appContext)
                } catch (e: Exception) {
                    Log.w("KuoteXApplication", "FirebaseAnalyticsHelper init: ${e.message}")
                }
                try {
                    com.example.data.FirestoreUserRoleManager.init(appContext)
                } catch (e: Exception) {
                    Log.w("KuoteXApplication", "FirestoreUserRoleManager init: ${e.message}")
                }
                try {
                    com.example.ui.media.MediaExpressionManager.init(appContext)
                } catch (e: Exception) {
                    Log.w("KuoteXApplication", "MediaExpressionManager init: ${e.message}")
                }
                try {
                    com.example.ui.channel.ChannelCustomizationManager.init(appContext)
                } catch (e: Exception) {
                    Log.w("KuoteXApplication", "ChannelCustomizationManager init: ${e.message}")
                }
                try {
                    com.example.ui.privacy.PrivacySettingsManager.init(appContext)
                } catch (e: Exception) {
                    Log.w("KuoteXApplication", "PrivacySettingsManager init: ${e.message}")
                }
                try {
                    // Pre-parse SharedPreferences XML off the main thread before AppViewModel construction
                    appContext.getSharedPreferences("neon_messenger_prefs", android.content.Context.MODE_PRIVATE)
                        .getString("theme", null)
                } catch (_: Exception) {
                }
                try {
                    com.example.data.sync.FirestoreBackgroundSyncWorker.schedulePeriodicSync(appContext)
                } catch (e: Exception) {
                    Log.w("KuoteXApplication", "FirestoreBackgroundSyncWorker schedule: ${e.message}")
                }
            } finally {
                if (!backgroundPrewarmDone.isCompleted) {
                    backgroundPrewarmDone.complete(Unit)
                }
            }
        }
    }

    private fun initFirebase() {
        try {
            if (FirebaseApp.getApps(this).isEmpty()) {
                val app = try {
                    FirebaseApp.initializeApp(this)
                } catch (e: Exception) {
                    null
                }

                if (app == null) {
                    val options = try {
                        FirebaseOptions.fromResource(this)
                    } catch (e: Exception) {
                        Log.w("KuoteXApplication", "FirebaseOptions.fromResource failed: ${e.message}")
                        null
                    }
                    if (options != null) {
                        FirebaseApp.initializeApp(this, options)
                    }
                }
                Log.i("KuoteXApplication", "Firebase initialized successfully")
            }
        } catch (e: Exception) {
            Log.w("KuoteXApplication", "FirebaseApp init error: ${e.message}")
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                if (android.os.Build.VERSION.SDK_INT >= 28) {
                    add(coil.decode.ImageDecoderDecoder.Factory())
                } else {
                    add(coil.decode.GifDecoder.Factory())
                }
            }
            .memoryCache {
                coil.memory.MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                coil.disk.DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(120L * 1024L * 1024L)
                    .build()
            }
            .crossfade(140)
            .build()
    }
}
