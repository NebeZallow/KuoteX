package com.example.miniapp

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.biometrics.BiometricManager as PlatformBiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.app.Activity
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.util.UUID

/**
 * Hardware bridge implementing Telegram Mini Apps native capabilities:
 * - HapticFeedback (impact, notification, selection)
 * - Accelerometer, Gyroscope, DeviceOrientation (Bot API 8.0)
 * - LocationManager (Bot API 8.0)
 * - BiometricManager (Bot API 7.2)
 */
class MiniAppHardwareBridge(
    private val context: Context,
    private val storage: MiniAppStorageManager,
    private val dispatchEvent: (eventType: String, payload: JSONObject) -> Unit
) {
    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private var accelerometerListener: SensorEventListener? = null
    private var gyroscopeListener: SensorEventListener? = null
    private var orientationListener: SensorEventListener? = null

    private var biometricInited = false
    private var biometricAccessRequested = false
    private var biometricAccessGranted = false
    private var biometricTokenSaved = false

    private val biometricDeviceId: String by lazy {
        val existing = storage.deviceGetItem("_kuotex_bio_device_id")
        if (!existing.isNullOrBlank()) existing else {
            val generated = "ktx_${UUID.randomUUID().toString().take(16)}"
            storage.deviceSetItem("_kuotex_bio_device_id", generated)
            generated
        }
    }

    // --- HapticFeedback ---

    @Suppress("DEPRECATION")
    fun triggerImpactHaptic(style: String) {
        val duration = when (style.lowercase()) {
            "light", "soft" -> 14L
            "medium" -> 26L
            "heavy", "rigid" -> 42L
            else -> 22L
        }
        val amplitude = when (style.lowercase()) {
            "light" -> 70
            "soft" -> 55
            "medium" -> 140
            "heavy" -> 220
            "rigid" -> 255
            else -> 120
        }
        vibrateOneShot(duration, amplitude)
    }

    fun triggerNotificationHaptic(type: String) {
        when (type.lowercase()) {
            "success" -> vibratePattern(longArrayOf(0, 18, 45, 28), intArrayOf(0, 120, 0, 200))
            "warning" -> vibratePattern(longArrayOf(0, 24, 50, 24), intArrayOf(0, 180, 0, 180))
            "error" -> vibratePattern(longArrayOf(0, 28, 36, 28, 36, 38), intArrayOf(0, 220, 0, 220, 0, 255))
            else -> vibrateOneShot(24L, 140)
        }
    }

    fun triggerSelectionHaptic() {
        vibrateOneShot(10L, 65)
    }

    @Suppress("DEPRECATION")
    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        runCatching {
            val v = getVibrator() ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
            } else {
                v.vibrate(durationMs)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun vibratePattern(timings: LongArray, amplitudes: IntArray) {
        runCatching {
            val v = getVibrator() ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else {
                v.vibrate(timings, -1)
            }
        }
    }

    // --- Accelerometer ---

    fun startAccelerometer(refreshRateMs: Int) {
        stopAccelerometer(emitEvent = false)
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensor == null || sensorManager == null) {
            dispatchEvent("accelerometerFailed", JSONObject().put("error", "UNSUPPORTED"))
            return
        }
        val minInterval = refreshRateMs.coerceIn(20, 1000)
        var lastEmit = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val now = System.currentTimeMillis()
                if (now - lastEmit < minInterval) return
                lastEmit = now
                dispatchEvent(
                    "accelerometerChanged",
                    JSONObject().apply {
                        put("x", event.values.getOrElse(0) { 0f }.toDouble())
                        put("y", event.values.getOrElse(1) { 0f }.toDouble())
                        put("z", event.values.getOrElse(2) { 0f }.toDouble())
                    }
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        val samplingUs = (minInterval * 1000).coerceAtLeast(20_000)
        val ok = sensorManager.registerListener(listener, sensor, samplingUs)
        if (ok) {
            accelerometerListener = listener
            dispatchEvent("accelerometerStarted", JSONObject())
        } else {
            dispatchEvent("accelerometerFailed", JSONObject().put("error", "UNSUPPORTED"))
        }
    }

    fun stopAccelerometer(emitEvent: Boolean = true) {
        accelerometerListener?.let { sensorManager?.unregisterListener(it) }
        accelerometerListener = null
        if (emitEvent) dispatchEvent("accelerometerStopped", JSONObject())
    }

    // --- Gyroscope ---

    fun startGyroscope(refreshRateMs: Int) {
        stopGyroscope(emitEvent = false)
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        if (sensor == null || sensorManager == null) {
            dispatchEvent("gyroscopeFailed", JSONObject().put("error", "UNSUPPORTED"))
            return
        }
        val minInterval = refreshRateMs.coerceIn(20, 1000)
        var lastEmit = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val now = System.currentTimeMillis()
                if (now - lastEmit < minInterval) return
                lastEmit = now
                dispatchEvent(
                    "gyroscopeChanged",
                    JSONObject().apply {
                        put("x", event.values.getOrElse(0) { 0f }.toDouble())
                        put("y", event.values.getOrElse(1) { 0f }.toDouble())
                        put("z", event.values.getOrElse(2) { 0f }.toDouble())
                    }
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        val samplingUs = (minInterval * 1000).coerceAtLeast(20_000)
        val ok = sensorManager.registerListener(listener, sensor, samplingUs)
        if (ok) {
            gyroscopeListener = listener
            dispatchEvent("gyroscopeStarted", JSONObject())
        } else {
            dispatchEvent("gyroscopeFailed", JSONObject().put("error", "UNSUPPORTED"))
        }
    }

    fun stopGyroscope(emitEvent: Boolean = true) {
        gyroscopeListener?.let { sensorManager?.unregisterListener(it) }
        gyroscopeListener = null
        if (emitEvent) dispatchEvent("gyroscopeStopped", JSONObject())
    }

    // --- DeviceOrientation ---

    fun startDeviceOrientation(refreshRateMs: Int, needAbsolute: Boolean) {
        stopDeviceOrientation(emitEvent = false)
        val sensorType = if (needAbsolute) Sensor.TYPE_ROTATION_VECTOR else Sensor.TYPE_GAME_ROTATION_VECTOR
        val sensor = sensorManager?.getDefaultSensor(sensorType)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sensor == null || sensorManager == null) {
            dispatchEvent("deviceOrientationFailed", JSONObject().put("error", "UNSUPPORTED"))
            return
        }
        val minInterval = refreshRateMs.coerceIn(20, 1000)
        var lastEmit = 0L
        val rotationMatrix = FloatArray(9)
        val orientationAngles = FloatArray(3)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val now = System.currentTimeMillis()
                if (now - lastEmit < minInterval) return
                lastEmit = now
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientationAngles)
                dispatchEvent(
                    "deviceOrientationChanged",
                    JSONObject().apply {
                        put("absolute", needAbsolute)
                        put("alpha", -orientationAngles[0].toDouble())
                        put("beta", -orientationAngles[1].toDouble())
                        put("gamma", orientationAngles[2].toDouble())
                    }
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        val samplingUs = (minInterval * 1000).coerceAtLeast(20_000)
        val ok = sensorManager.registerListener(listener, sensor, samplingUs)
        if (ok) {
            orientationListener = listener
            dispatchEvent("deviceOrientationStarted", JSONObject())
        } else {
            dispatchEvent("deviceOrientationFailed", JSONObject().put("error", "UNSUPPORTED"))
        }
    }

    fun stopDeviceOrientation(emitEvent: Boolean = true) {
        orientationListener?.let { sensorManager?.unregisterListener(it) }
        orientationListener = null
        if (emitEvent) dispatchEvent("deviceOrientationStopped", JSONObject())
    }

    // --- LocationManager ---

    fun isLocationPermissionGranted(): Boolean {
        val fine = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun emitLocationManagerStatus() {
        val granted = isLocationPermissionGranted()
        dispatchEvent(
            "locationManagerUpdated",
            JSONObject().apply {
                put("available", true)
                put("access_requested", true)
                put("access_granted", granted)
            }
        )
    }

    @SuppressLint("MissingPermission")
    fun emitCurrentLocation() {
        if (!isLocationPermissionGranted()) {
            dispatchEvent("locationRequested", JSONObject().put("available", false))
            return
        }
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val loc = runCatching {
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            providers.firstNotNullOfOrNull { provider ->
                if (lm?.isProviderEnabled(provider) == true) lm.getLastKnownLocation(provider) else null
            } ?: providers.firstNotNullOfOrNull { lm?.getLastKnownLocation(it) }
        }.getOrNull()

        if (loc != null) {
            dispatchEvent(
                "locationRequested",
                JSONObject().apply {
                    put("available", true)
                    put("latitude", loc.latitude)
                    put("longitude", loc.longitude)
                    put("altitude", if (loc.hasAltitude()) loc.altitude else JSONObject.NULL)
                    put("course", if (loc.hasBearing()) loc.bearing.toDouble() else JSONObject.NULL)
                    put("speed", if (loc.hasSpeed()) loc.speed.toDouble() else JSONObject.NULL)
                    put("horizontal_accuracy", if (loc.hasAccuracy()) loc.accuracy.toDouble() else JSONObject.NULL)
                }
            )
        } else {
            dispatchEvent("locationRequested", JSONObject().put("available", false))
        }
    }

    // --- BiometricManager ---

    fun initBiometrics() {
        biometricInited = true
        val (_, hasToken) = storage.secureGetItem("_kuotex_bio_token")
        biometricTokenSaved = hasToken
        emitBiometricUpdated()
    }

    fun requestBiometricAccess(reason: String) {
        biometricAccessRequested = true
        biometricAccessGranted = isBiometricHardwareAvailable()
        emitBiometricUpdated()
    }

    fun authenticateBiometrics(reason: String) {
        val activity = context.findActivity()
        if (!isBiometricHardwareAvailable() || activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            dispatchEvent(
                "biometricAuthRequested",
                JSONObject().apply {
                    put("status", "failed")
                }
            )
            return
        }
        runCatching {
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt.Builder(activity)
                .setTitle("Подтверждение Mini App")
                .setSubtitle(reason.ifBlank { "Используйте биометрию для подтверждения действия" })
                .setNegativeButton("Отмена", executor) { _, _ ->
                    dispatchEvent("biometricAuthRequested", JSONObject().put("status", "failed"))
                }
                .build()
            prompt.authenticate(
                CancellationSignal(),
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        val (token, _) = storage.secureGetItem("_kuotex_bio_token")
                        dispatchEvent(
                            "biometricAuthRequested",
                            JSONObject().apply {
                                put("status", "authorized")
                                if (!token.isNullOrEmpty()) put("token", token)
                            }
                        )
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        dispatchEvent("biometricAuthRequested", JSONObject().put("status", "failed"))
                    }

                    override fun onAuthenticationFailed() {
                        // Allow user retry inside system prompt
                    }
                }
            )
        }.onFailure {
            dispatchEvent("biometricAuthRequested", JSONObject().put("status", "failed"))
        }
    }

    fun updateBiometricToken(token: String) {
        val ok = if (token.isEmpty()) {
            biometricTokenSaved = false
            storage.secureRemoveItem("_kuotex_bio_token")
        } else {
            val (saved, _) = storage.secureSetItem("_kuotex_bio_token", token)
            biometricTokenSaved = saved
            saved
        }
        dispatchEvent(
            "biometricTokenUpdated",
            JSONObject().put("isUpdated", ok)
        )
        emitBiometricUpdated()
    }

    private fun isBiometricHardwareAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val bm = appContext.getSystemService(PlatformBiometricManager::class.java) ?: return false
        val status = bm.canAuthenticate(PlatformBiometricManager.Authenticators.BIOMETRIC_WEAK)
        return status == PlatformBiometricManager.BIOMETRIC_SUCCESS
    }

    private fun emitBiometricUpdated() {
        val available = isBiometricHardwareAvailable()
        dispatchEvent(
            "biometricManagerUpdated",
            JSONObject().apply {
                put("available", available)
                put("type", if (available) "fingerprint" else "unknown")
                put("access_requested", biometricAccessRequested)
                put("access_granted", biometricAccessGranted)
                put("token_saved", biometricTokenSaved)
                put("device_id", biometricDeviceId)
            }
        )
    }

    fun release() {
        stopAccelerometer(emitEvent = false)
        stopGyroscope(emitEvent = false)
        stopDeviceOrientation(emitEvent = false)
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
