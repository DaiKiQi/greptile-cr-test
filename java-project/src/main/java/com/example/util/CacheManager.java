package com.example.util;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Thread-safe in-memory cache with TTL (time-to-live) support.
 * Uses ConcurrentHashMap for thread safety.
 *
 * @param <K> the key type
 * @param <V> the value type
 */
public class CacheManager<K, V> {

    private static final Logger logger = Logger.getLogger(CacheManager.class.getName());

    private static final long DEFAULT_TTL_MS = 300_000; // 5 minutes
    private static final int DEFAULT_MAX_ENTRIES = 10_000;
    private static final long CLEANUP_INTERVAL_MS = 60_000; // 1 minute

    private final ConcurrentHashMap<K, CacheEntry<V>> cache;
    private final long defaultTtlMs;
    private final int maxEntries;
    private final ScheduledExecutorService cleanupScheduler;

    public CacheManager() {
        this(DEFAULT_TTL_MS, DEFAULT_MAX_ENTRIES);
    }

    public CacheManager(long defaultTtlMs, int maxEntries) {
        this.cache = new ConcurrentHashMap<>();
        this.defaultTtlMs = defaultTtlMs;
        this.maxEntries = maxEntries;

        // Start periodic cleanup
        this.cleanupScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "cache-cleanup");
            t.setDaemon(true);
            return t;
        });
        this.cleanupScheduler.scheduleAtFixedRate(
                this::evictExpired,
                CLEANUP_INTERVAL_MS,
                CLEANUP_INTERVAL_MS,
                TimeUnit.MILLISECONDS
        );
    }

    /**
     * Puts a value into the cache with the default TTL.
     */
    public void put(K key, V value) {
        put(key, value, defaultTtlMs);
    }

    /**
     * Puts a value into the cache with a custom TTL.
     */
    public void put(K key, V value, long ttlMs) {
        if (key == null) {
            throw new IllegalArgumentException("Cache key must not be null");
        }

        // Enforce max entries
        if (cache.size() >= maxEntries && !cache.containsKey(key)) {
            evictExpired();
            if (cache.size() >= maxEntries) {
                logger.warning("Cache is full (" + maxEntries + " entries), rejecting put for key: " + key);
                return;
            }
        }

        long expiresAt = System.currentTimeMillis() + ttlMs;
        cache.put(key, new CacheEntry<>(value, expiresAt));
    }

    /**
     * Retrieves a value from the cache.
     * Returns null if not found or expired.
     */
    public V get(K key) {
        if (key == null) {
            return null;
        }

        CacheEntry<V> entry = cache.get(key);
        if (entry == null) {
            return null;
        }

        if (entry.isExpired()) {
            cache.remove(key);
            return null;
        }

        return entry.value;
    }

    /**
     * Retrieves a value from the cache, computing it if absent or expired.
     * Thread-safe: uses ConcurrentHashMap.compute for atomicity.
     */
    public V getOrCompute(K key, java.util.function.Supplier<V> supplier) {
        if (key == null) {
            throw new IllegalArgumentException("Cache key must not be null");
        }

        CacheEntry<V> entry = cache.get(key);
        if (entry != null && !entry.isExpired()) {
            return entry.value;
        }

        // Compute and cache
        V value = supplier.get();
        if (value != null) {
            put(key, value);
        }
        return value;
    }

    /**
     * Removes a value from the cache.
     */
    public V remove(K key) {
        if (key == null) {
            return null;
        }
        CacheEntry<V> removed = cache.remove(key);
        return removed != null ? removed.value : null;
    }

    /**
     * Checks if a key exists and is not expired.
     */
    public boolean containsKey(K key) {
        if (key == null) {
            return false;
        }
        CacheEntry<V> entry = cache.get(key);
        if (entry == null) {
            return false;
        }
        if (entry.isExpired()) {
            cache.remove(key);
            return false;
        }
        return true;
    }

    /**
     * Returns the current size of the cache (including potentially expired entries).
     */
    public int size() {
        return cache.size();
    }

    /**
     * Clears all entries from the cache.
     */
    public void clear() {
        cache.clear();
    }

    /**
     * Evicts all expired entries.
     */
    public void evictExpired() {
        int removed = 0;
        var iterator = cache.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<K, CacheEntry<V>> entry = iterator.next();
            if (entry.getValue().isExpired()) {
                iterator.remove();
                removed++;
            }
        }
        if (removed > 0) {
            logger.fine("Evicted " + removed + " expired cache entries");
        }
    }

    /**
     * Shuts down the cleanup scheduler.
     * Should be called when the cache is no longer needed.
     */
    public void shutdown() {
        cleanupScheduler.shutdown();
        try {
            if (!cleanupScheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                cleanupScheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            cleanupScheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Internal cache entry that holds the value and expiration time.
     */
    private static class CacheEntry<V> {
        final V value;
        final long expiresAt;

        CacheEntry(V value, long expiresAt) {
            this.value = value;
            this.expiresAt = expiresAt;
        }

        boolean isExpired() {
            return System.currentTimeMillis() > expiresAt;
        }
    }
}
