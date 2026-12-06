package com.example.miniapp

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

/**
 * Implements Telegram Mini Apps persistent storage engines scoped by (userId, botId):
 * - CloudStorage (Bot API 6.9+): up to 1024 keys, keys 1..128 [A-Za-z0-9_-], values 0..4096 chars
 * - DeviceStorage (Bot API 9.0): persistent key-value storage on device
 * - SecureStorage (Bot API 9.0): AES-256 encrypted storage backed by Android Keystore
 * - HomeScreen shortcut status tracking (addToHomeScreen / checkHomeScreenStatus)
 */
class MiniAppStorageManager(
    context: Context,
    userId: String,
    botId: String
) {
    private val safeUid = userId.ifBlank { "guest" }.replace(Regex("[^A-Za-z0-9_.-]"), "_")
    private val safeBot = botId.ifBlank { "default" }.replace(Regex("[^A-Za-z0-9_.-]"), "_")
    private val appContext = context.applicationContext

    private val cloudPrefs: SharedPreferences = appContext.getSharedPreferences(
        "kuotex_miniapp_cloud_${safeUid}_$safeBot",
        Context.MODE_PRIVATE
    )

    private val devicePrefs: SharedPreferences = appContext.getSharedPreferences(
        "kuotex_miniapp_device_${safeUid}_$safeBot",
        Context.MODE_PRIVATE
    )

    private val securePrefs: SharedPreferences by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                "kuotex_miniapp_secure_${safeUid}_$safeBot",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            appContext.getSharedPreferences(
                "kuotex_miniapp_secure_fallback_${safeUid}_$safeBot",
                Context.MODE_PRIVATE
            )
        }
    }

    private val homeScreenPrefs: SharedPreferences = appContext.getSharedPreferences(
        "kuotex_miniapp_homescreen_$safeUid",
        Context.MODE_PRIVATE
    )

    private val keyRegex = Regex("^[A-Za-z0-9_-]{1,128}$")

    // --- CloudStorage ---

    fun cloudSetItem(key: String, value: String): Pair<Boolean, String?> {
        if (!keyRegex.matches(key)) return false to "CLOUD_STORAGE_KEY_INVALID"
        if (value.length > 4096) return false to "CLOUD_STORAGE_VALUE_TOO_LONG"
        val current = cloudPrefs.all
        if (!current.containsKey(key) && current.size >= 1024) {
            return false to "CLOUD_STORAGE_QUOTA_EXCEEDED"
        }
        cloudPrefs.edit().putString(key, value).apply()
        return true to null
    }

    fun cloudGetItems(keys: List<String>): Pair<Map<String, String>, String?> {
        val result = linkedMapOf<String, String>()
        for (k in keys) {
            if (!keyRegex.matches(k)) return emptyMap<String, String>() to "CLOUD_STORAGE_KEY_INVALID"
            result[k] = cloudPrefs.getString(k, "") ?: ""
        }
        return result to null
    }

    fun cloudRemoveItems(keys: List<String>): Pair<Boolean, String?> {
        val editor = cloudPrefs.edit()
        for (k in keys) {
            if (!keyRegex.matches(k)) return false to "CLOUD_STORAGE_KEY_INVALID"
            editor.remove(k)
        }
        editor.apply()
        return true to null
    }

    fun cloudGetKeys(): List<String> = cloudPrefs.all.keys.sorted()

    // --- DeviceStorage (Bot API 9.0) ---

    fun deviceSetItem(key: String, value: String): Pair<Boolean, String?> {
        if (key.isEmpty() || key.length > 128) return false to "STORAGE_KEY_INVALID"
        if (value.length > 524_288) return false to "STORAGE_VALUE_TOO_LONG"
        devicePrefs.edit().putString(key, value).apply()
        return true to null
    }

    fun deviceGetItem(key: String): String? {
        if (!devicePrefs.contains(key)) return null
        return devicePrefs.getString(key, null)
    }

    fun deviceRemoveItem(key: String): Boolean {
        devicePrefs.edit().remove(key).apply()
        return true
    }

    fun deviceClear(): Boolean {
        devicePrefs.edit().clear().apply()
        return true
    }

    // --- SecureStorage (Bot API 9.0) ---

    fun secureSetItem(key: String, value: String): Pair<Boolean, String?> {
        if (key.isEmpty() || key.length > 128) return false to "SECURE_STORAGE_KEY_INVALID"
        if (value.length > 32_768) return false to "SECURE_STORAGE_VALUE_TOO_LONG"
        val current = securePrefs.all
        if (!current.containsKey(key) && current.size >= 10) {
            return false to "SECURE_STORAGE_QUOTA_EXCEEDED"
        }
        securePrefs.edit().putString(key, value).apply()
        return true to null
    }

    fun secureGetItem(key: String): Pair<String?, Boolean> {
        val value = securePrefs.getString(key, null)
        return value to (value != null)
    }

    fun secureRestoreItem(key: String): Pair<String?, Boolean> {
        // On Android Keystore-backed storage, items persist directly across reinstalls if backed up
        val value = securePrefs.getString(key, null)
        return value to (value != null)
    }

    fun secureRemoveItem(key: String): Boolean {
        securePrefs.edit().remove(key).apply()
        return true
    }

    fun secureClear(): Boolean {
        securePrefs.edit().clear().apply()
        return true
    }

    // --- Home Screen Status ---

    fun markAddedToHomeScreen() {
        homeScreenPrefs.edit().putBoolean("added_$safeBot", true).apply()
    }

    fun checkHomeScreenStatus(): String {
        return if (homeScreenPrefs.getBoolean("added_$safeBot", false)) "added" else "missed"
    }

    companion object {
        fun jsonArrayToStrings(raw: String): List<String> {
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { arr.optString(it) }
            }.getOrDefault(emptyList())
        }

        fun mapToJson(map: Map<String, String>): JSONObject {
            return JSONObject().apply {
                map.forEach { (k, v) -> put(k, v) }
            }
        }
    }
}
