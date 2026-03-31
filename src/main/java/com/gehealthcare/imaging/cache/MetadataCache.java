package com.gehealthcare.imaging.cache;

import com.gehealthcare.imaging.model.ProcessingResult;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe, capacity-bounded LRU (Least Recently Used) cache for
 * {@link ProcessingResult} objects, keyed by source file name.
 *
 * <h3>Implementation details</h3>
 * <ul>
 *   <li>Backed by a {@link LinkedHashMap} with {@code accessOrder=true} for O(1) LRU eviction.</li>
 *   <li>Wrapped with {@link Collections#synchronizedMap} for thread safety on individual ops.</li>
 *   <li>Hit/miss statistics tracked with {@link AtomicLong} counters (lock-free).</li>
 * </ul>
 *
 * <h3>Why not ConcurrentHashMap?</h3>
 * {@code ConcurrentHashMap} is excellent for high-concurrency reads, but it has no
 * built-in ordering, making LRU eviction impossible without an external data structure.
 * A synchronized {@code LinkedHashMap} gives us ordering and simplicity at the cost
 * of coarser locking — a good trade-off for a cache that's read-mostly and not on the
 * critical hot path.
 *
 * <p>For a truly high-throughput cache, consider Caffeine or Guava Cache — but implementing
 * it from scratch demonstrates the underlying mechanics to interviewers.
 */
public class MetadataCache {

    private final int maxCapacity;
    private final Map<String, ProcessingResult> store;

    // Statistics — AtomicLong avoids synchronization overhead for counters
    private final AtomicLong hitCount  = new AtomicLong(0);
    private final AtomicLong missCount = new AtomicLong(0);
    private final AtomicLong evictions = new AtomicLong(0);

    /**
     * @param maxCapacity maximum number of entries; oldest-accessed entry is evicted when full.
     *                    Must be at least 1.
     */
    public MetadataCache(int maxCapacity) {
        if (maxCapacity < 1) throw new IllegalArgumentException("maxCapacity must be >= 1");
        this.maxCapacity = maxCapacity;
        this.store = Collections.synchronizedMap(
                new LinkedHashMap<>(maxCapacity, 0.75f, /* accessOrder= */ true) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<String, ProcessingResult> eldest) {
                        boolean shouldEvict = size() > maxCapacity;
                        if (shouldEvict) evictions.incrementAndGet();
                        return shouldEvict;
                    }
                });
    }

    /**
     * Stores a processing result.
     *
     * @param key    typically the source file name
     * @param result the result to cache; must not be null
     */
    public void put(String key, ProcessingResult result) {
        if (key == null || key.isBlank()) throw new IllegalArgumentException("Cache key must not be blank");
        if (result == null) throw new IllegalArgumentException("Cache value must not be null");
        store.put(key, result);
    }

    /**
     * Retrieves a cached result, recording a hit or miss.
     *
     * @param key the file name key
     * @return an {@link Optional} containing the result, or empty on cache miss
     */
    public Optional<ProcessingResult> get(String key) {
        ProcessingResult result = store.get(key);
        if (result != null) {
            hitCount.incrementAndGet();
            return Optional.of(result);
        }
        missCount.incrementAndGet();
        return Optional.empty();
    }

    /** Returns true if the cache contains an entry for the given key. */
    public boolean containsKey(String key) {
        return store.containsKey(key);
    }

    /** Removes a specific entry. Useful for invalidating stale data. */
    public void invalidate(String key) {
        store.remove(key);
    }

    /** Clears all entries and resets statistics. */
    public void clear() {
        store.clear();
        hitCount.set(0);
        missCount.set(0);
        evictions.set(0);
    }

    /** Returns the number of entries currently in the cache. */
    public int size() { return store.size(); }

    public int getMaxCapacity() { return maxCapacity; }
    public long getHitCount()   { return hitCount.get(); }
    public long getMissCount()  { return missCount.get(); }
    public long getEvictions()  { return evictions.get(); }

    /**
     * Returns the cache hit ratio (0.0 – 1.0).
     * Returns 0.0 if no lookups have been made yet.
     */
    public double getHitRatio() {
        long total = hitCount.get() + missCount.get();
        return total == 0 ? 0.0 : (double) hitCount.get() / total;
    }

    @Override
    public String toString() {
        return String.format("MetadataCache{size=%d/%d, hits=%d, misses=%d, evictions=%d, hitRatio=%.1f%%}",
                size(), maxCapacity, hitCount.get(), missCount.get(), evictions.get(), getHitRatio() * 100);
    }
}
