package com.example.crypto

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DecryptedMessageCacheManagerTest {

    @Test
    fun `enforces strict maximum capacity of 200 items`() {
        val cache = DecryptedMessageCacheManager()
        assertEquals(200, DecryptedMessageCacheManager.DEFAULT_MAX_CAPACITY)
        assertEquals(200, cache.maxCapacity)

        for (i in 1..250) {
            cache.put("e2e:signal:2:env_$i", "plaintext_$i", sessionScope = "peer_1")
        }

        assertEquals(200, cache.size())
        val stats = cache.snapshotStats()
        assertEquals(200, stats.size)
        assertEquals(200, stats.maxCapacity)
        assertEquals(50L, stats.evictions)

        for (i in 1..50) {
            assertNull("Entry $i should have been evicted", cache.get("e2e:signal:2:env_$i", "peer_1"))
        }
        for (i in 51..250) {
            assertEquals("plaintext_$i", cache.get("e2e:signal:2:env_$i", "peer_1"))
        }
    }

    @Test
    fun `accessing an older item promotes it and evicts least recently used item`() {
        val cache = DecryptedMessageCacheManager()

        for (i in 1..200) {
            cache.put("env_$i", "plain_$i", sessionScope = "peer_a")
        }

        // Access env_1 so it becomes most recently used; env_2 is now least recently used.
        assertEquals("plain_1", cache.get("env_1", "peer_a"))

        // Inserting one more item must evict env_2, keeping env_1.
        cache.put("env_201", "plain_201", sessionScope = "peer_a")

        assertEquals(200, cache.size())
        assertEquals("plain_1", cache.get("env_1", "peer_a"))
        assertNull(cache.get("env_2", "peer_a"))
        assertEquals("plain_201", cache.get("env_201", "peer_a"))
    }

    @Test
    fun `updating existing key updates value and recency without exceeding capacity`() {
        val cache = DecryptedMessageCacheManager()

        for (i in 1..200) {
            cache.put("env_$i", "plain_$i", sessionScope = "peer_u")
        }

        cache.put("env_1", "plain_1_updated", sessionScope = "peer_u")
        cache.put("env_201", "plain_201", sessionScope = "peer_u")

        assertEquals(200, cache.size())
        assertEquals("plain_1_updated", cache.get("env_1", "peer_u"))
        assertNull(cache.get("env_2", "peer_u"))
    }

    @Test
    fun `invalidateScope purges matching scope entries immediately and preserves other scopes`() {
        val cache = DecryptedMessageCacheManager()
        cache.put("env_1", "alice_secret_1", sessionScope = "alice")
        cache.put("env_2", "alice_secret_2", sessionScope = "alice")
        cache.put("env_3", "bob_secret_1", sessionScope = "bob")

        val removed = cache.invalidateScope("alice")
        assertEquals(2, removed)
        assertEquals(1, cache.size())

        assertNull(cache.get("env_1", "alice"))
        assertNull(cache.get("env_2", "alice"))
        assertEquals("bob_secret_1", cache.get("env_3", "bob"))

        // Re-adding under the same envelope after scope invalidation works under the new epoch
        cache.put("env_1", "alice_new_epoch", sessionScope = "alice")
        assertEquals("alice_new_epoch", cache.get("env_1", "alice"))
    }

    @Test
    fun `purgeLegacySharedPreferences wipes legacy cache keys without touching unrelated prefs`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("neon_messenger_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .clear()
            .putString("msg_cache_abc123", "leaked_plaintext_1")
            .putString("msg_cache_def456", "leaked_plaintext_2")
            .putInt("cache_epoch_peer1", 3)
            .putString("app_theme", "neon_dark")
            .commit()

        val cache = DecryptedMessageCacheManager()
        val removed = cache.purgeLegacySharedPreferences(context)

        assertEquals(3, removed)
        assertFalse(prefs.contains("msg_cache_abc123"))
        assertFalse(prefs.contains("msg_cache_def456"))
        assertFalse(prefs.contains("cache_epoch_peer1"))
        assertEquals("neon_dark", prefs.getString("app_theme", null))

        // Storing decrypted messages in cache must never write anything back to SharedPreferences
        cache.put("e2e:signal:2:fresh", "fresh_plaintext", sessionScope = "peer1")
        assertEquals("fresh_plaintext", cache.get("e2e:signal:2:fresh", sessionScope = "peer1"))
        assertEquals(1, prefs.all.size)
    }

    @Test
    fun `clear removes all entries and contains does not mutate LRU stats`() {
        val cache = DecryptedMessageCacheManager()
        cache.put("env_1", "plain_1", "scope_a")

        assertTrue(cache.contains("env_1", "scope_a"))
        assertFalse(cache.contains("env_missing", "scope_a"))
        val statsBeforeGet = cache.snapshotStats()
        assertEquals(0L, statsBeforeGet.hits)
        assertEquals(0L, statsBeforeGet.misses)

        cache.clear()
        assertEquals(0, cache.size())
        assertNull(cache.get("env_1", "scope_a"))
    }

    @Test
    fun `concurrent reads and writes stay bounded at 200 entries`() {
        val cache = DecryptedMessageCacheManager()
        val workers = 8
        val iterationsPerWorker = 150
        val pool = Executors.newFixedThreadPool(workers)
        val latch = CountDownLatch(workers)

        repeat(workers) { workerId ->
            pool.submit {
                try {
                    for (i in 1..iterationsPerWorker) {
                        val env = "env_${workerId}_$i"
                        cache.put(env, "plain_${workerId}_$i", sessionScope = "peer_$workerId")
                        cache.get(env, sessionScope = "peer_$workerId")
                    }
                } finally {
                    latch.countDown()
                }
            }
        }

        assertTrue(latch.await(15, TimeUnit.SECONDS))
        pool.shutdown()
        assertEquals(200, cache.size())
        assertTrue(cache.snapshotStats().evictions > 0L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non-positive capacity is rejected`() {
        DecryptedMessageCacheManager(maxCapacity = 0)
    }
}
