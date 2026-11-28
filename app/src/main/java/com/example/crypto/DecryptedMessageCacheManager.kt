package com.example.crypto

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest

/**
 * Thread-safe, memory-only LRU (Least Recently Used) cache manager for decrypted message
 * storage.
 *
 * Replaces legacy unbounded key-value storage in SharedPreferences / EncryptedSharedPreferences:
 * - Enforces a strict maximum capacity of [maxCapacity] items (default: 200) using access-order
 *   LRU eviction to prevent unbounded memory growth and leaks.
 * - Never writes decrypted message plaintexts to SharedPreferences or disk.
 * - Hashes lookup keys with SHA-256 (`sessionScope + epoch + wireEnvelope`) so raw ciphertexts
 *   and scope identifiers are not stored directly as map keys.
 * - Supports immediate scope invalidation ([invalidateScope]) on session reset, key rotation,
 *   or identity change so stale plaintexts are evicted from RAM immediately.
 * - Provides [purgeLegacySharedPreferences] to wipe any legacy `msg_cache_*` and `cache_epoch_*`
 *   keys left behind in SharedPreferences.
 */
class DecryptedMessageCacheManager(
    val maxCapacity: Int = DEFAULT_MAX_CAPACITY
) {
    init {
        require(maxCapacity > 0) { "maxCapacity must be positive, was $maxCapacity" }
    }

    data class CacheStats(
        val size: Int,
        val maxCapacity: Int,
        val hits: Long,
        val misses: Long,
        val evictions: Long
    )

    private data class CacheEntry(
        val sessionScope: String,
        val plaintext: String
    )

    private val lock = Any()
    private val scopeEpochs = HashMap<String, Int>()
    private var hits: Long = 0L
    private var misses: Long = 0L
    private var evictions: Long = 0L

    private val lruCache = object : LinkedHashMap<String, CacheEntry>(
        minOf(maxCapacity, 32),
        0.75f,
        true
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean {
            val shouldEvict = size > maxCapacity
            if (shouldEvict) {
                evictions++
            }
            return shouldEvict
        }
    }

    /**
     * Caches [plaintext] for [wireEnvelope] within [sessionScope].
     *
     * If the cache is already at [maxCapacity] and this is a new key, the least recently
     * used entry is automatically evicted. Updating an existing key promotes it to
     * most-recently-used.
     */
    fun put(
        wireEnvelope: String,
        plaintext: String,
        sessionScope: String = DEFAULT_SCOPE
    ) {
        val normalizedScope = normalizeScope(sessionScope)
        synchronized(lock) {
            val epoch = scopeEpochs[normalizedScope] ?: 0
            val key = buildCacheKey(normalizedScope, epoch, wireEnvelope)
            lruCache[key] = CacheEntry(normalizedScope, plaintext)
        }
    }

    /**
     * Retrieves cached plaintext for [wireEnvelope] within [sessionScope], or `null` if absent.
     *
     * Accessing a cached entry promotes it to most-recently-used.
     */
    fun get(
        wireEnvelope: String,
        sessionScope: String = DEFAULT_SCOPE
    ): String? {
        val normalizedScope = normalizeScope(sessionScope)
        synchronized(lock) {
            val epoch = scopeEpochs[normalizedScope] ?: 0
            val key = buildCacheKey(normalizedScope, epoch, wireEnvelope)
            val entry = lruCache[key]
            return if (entry != null) {
                hits++
                entry.plaintext
            } else {
                misses++
                null
            }
        }
    }

    /**
     * Returns whether [wireEnvelope] is currently cached in [sessionScope] without
     * modifying LRU recency order or hit/miss counters.
     */
    fun contains(
        wireEnvelope: String,
        sessionScope: String = DEFAULT_SCOPE
    ): Boolean {
        val normalizedScope = normalizeScope(sessionScope)
        synchronized(lock) {
            val epoch = scopeEpochs[normalizedScope] ?: 0
            val key = buildCacheKey(normalizedScope, epoch, wireEnvelope)
            return lruCache.containsKey(key)
        }
    }

    /**
     * Returns the current number of entries stored in the cache (always `<= maxCapacity`).
     */
    fun size(): Int = synchronized(lock) { lruCache.size }

    /**
     * Advances the cache epoch for [sessionScope] and immediately removes all cached plaintexts
     * associated with that scope from memory.
     *
     * @return the number of cached entries removed.
     */
    fun invalidateScope(sessionScope: String): Int {
        val normalizedScope = normalizeScope(sessionScope)
        synchronized(lock) {
            val nextEpoch = (scopeEpochs[normalizedScope] ?: 0) + 1
            scopeEpochs[normalizedScope] = nextEpoch
            var removed = 0
            val iterator = lruCache.entries.iterator()
            while (iterator.hasNext()) {
                if (iterator.next().value.sessionScope == normalizedScope) {
                    iterator.remove()
                    removed++
                }
            }
            return removed
        }
    }

    /**
     * Clears all cached plaintexts and resets scope epochs.
     */
    fun clear() {
        synchronized(lock) {
            lruCache.clear()
            scopeEpochs.clear()
        }
    }

    /**
     * Returns a thread-safe snapshot of current cache occupancy and access statistics.
     */
    fun snapshotStats(): CacheStats = synchronized(lock) {
        CacheStats(
            size = lruCache.size,
            maxCapacity = maxCapacity,
            hits = hits,
            misses = misses,
            evictions = evictions
        )
    }

    /**
     * Removes any legacy unbounded decrypted-message cache keys (`msg_cache_*` and
     * `cache_epoch_*`) from [prefs] so plaintext artifacts are not retained on disk.
     *
     * @return the number of legacy keys removed.
     */
    fun purgeLegacySharedPreferences(prefs: SharedPreferences): Int {
        val legacyKeys = prefs.all.keys.filter { key ->
            key.startsWith(LEGACY_CACHE_KEY_PREFIX) || key.startsWith(LEGACY_EPOCH_KEY_PREFIX)
        }
        if (legacyKeys.isEmpty()) return 0
        val editor = prefs.edit()
        for (key in legacyKeys) {
            editor.remove(key)
        }
        editor.apply()
        return legacyKeys.size
    }

    /**
     * Purges legacy decrypted-message cache keys from standard SharedPreferences files
     * associated with [context].
     */
    fun purgeLegacySharedPreferences(
        context: Context,
        preferencesNames: List<String> = DEFAULT_LEGACY_PREFS_NAMES
    ): Int {
        val appContext = context.applicationContext ?: context
        var totalRemoved = 0
        for (name in preferencesNames) {
            val prefs = runCatching {
                appContext.getSharedPreferences(name, Context.MODE_PRIVATE)
            }.getOrNull() ?: continue
            totalRemoved += purgeLegacySharedPreferences(prefs)
        }
        return totalRemoved
    }

    private fun normalizeScope(sessionScope: String): String =
        sessionScope.trim().ifEmpty { DEFAULT_SCOPE }

    private fun buildCacheKey(sessionScope: String, epoch: Int, wireEnvelope: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$sessionScope:$epoch:$wireEnvelope".toByteArray(Charsets.UTF_8))
        return LEGACY_CACHE_KEY_PREFIX + toHex(digest)
    }

    private fun toHex(bytes: ByteArray): String {
        val hexChars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hexChars[i * 2] = HEX_DIGITS[v ushr 4]
            hexChars[i * 2 + 1] = HEX_DIGITS[v and 0x0F]
        }
        return String(hexChars)
    }

    companion object {
        const val DEFAULT_MAX_CAPACITY = 200
        const val DEFAULT_SCOPE = "_global_"
        internal const val LEGACY_CACHE_KEY_PREFIX = "msg_cache_"
        internal const val LEGACY_EPOCH_KEY_PREFIX = "cache_epoch_"
        private val DEFAULT_LEGACY_PREFS_NAMES = listOf("neon_messenger_prefs")
        private val HEX_DIGITS = "0123456789abcdef".toCharArray()
    }
}
