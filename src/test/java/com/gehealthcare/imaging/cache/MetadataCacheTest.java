package com.gehealthcare.imaging.cache;

import com.gehealthcare.imaging.model.ProcessingResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("MetadataCache")
class MetadataCacheTest {

    private MetadataCache cache;

    private ProcessingResult successResult() {
        return ProcessingResult.builder()
                .status(ProcessingResult.Status.SUCCESS)
                .processingThread("test-thread")
                .build();
    }

    @BeforeEach
    void setUp() {
        cache = new MetadataCache(3); // small capacity to test eviction
    }

    @Nested
    @DisplayName("Construction")
    class ConstructionTests {

        @Test
        @DisplayName("throws IllegalArgumentException when capacity < 1")
        void rejectsZeroCapacity() {
            assertThrows(IllegalArgumentException.class, () -> new MetadataCache(0));
            assertThrows(IllegalArgumentException.class, () -> new MetadataCache(-5));
        }

        @Test
        @DisplayName("starts empty with zero stats")
        void startsEmpty() {
            assertEquals(0, cache.size());
            assertEquals(0, cache.getHitCount());
            assertEquals(0, cache.getMissCount());
            assertEquals(0, cache.getEvictions());
        }
    }

    @Nested
    @DisplayName("put() and get()")
    class PutGetTests {

        @Test
        @DisplayName("stores and retrieves a result by key")
        void storeAndRetrieve() {
            var result = successResult();
            cache.put("scan_001.json", result);
            Optional<ProcessingResult> found = cache.get("scan_001.json");
            assertTrue(found.isPresent());
            assertSame(result, found.get());
        }

        @Test
        @DisplayName("returns empty Optional on cache miss")
        void missReturnsEmpty() {
            Optional<ProcessingResult> found = cache.get("nonexistent.json");
            assertTrue(found.isEmpty());
        }

        @Test
        @DisplayName("throws when key is blank")
        void rejectsBlankKey() {
            assertThrows(IllegalArgumentException.class,
                    () -> cache.put("  ", successResult()));
        }

        @Test
        @DisplayName("throws when value is null")
        void rejectsNullValue() {
            assertThrows(IllegalArgumentException.class,
                    () -> cache.put("scan.json", null));
        }

        @Test
        @DisplayName("overwriting a key replaces the value")
        void overwriteReplacesValue() {
            var r1 = successResult();
            var r2 = successResult();
            cache.put("scan.json", r1);
            cache.put("scan.json", r2);
            assertSame(r2, cache.get("scan.json").get());
            assertEquals(1, cache.size());
        }
    }

    @Nested
    @DisplayName("Statistics")
    class StatisticsTests {

        @Test
        @DisplayName("increments hitCount on cache hit")
        void tracksHits() {
            cache.put("a.json", successResult());
            cache.get("a.json");
            cache.get("a.json");
            assertEquals(2, cache.getHitCount());
            assertEquals(0, cache.getMissCount());
        }

        @Test
        @DisplayName("increments missCount on cache miss")
        void tracksMisses() {
            cache.get("missing.json");
            cache.get("also_missing.json");
            assertEquals(0, cache.getHitCount());
            assertEquals(2, cache.getMissCount());
        }

        @Test
        @DisplayName("hitRatio is 0.0 when no lookups made")
        void hitRatioZeroWhenNoLookups() {
            assertEquals(0.0, cache.getHitRatio(), 1e-9);
        }

        @Test
        @DisplayName("hitRatio is 0.5 with equal hits and misses")
        void hitRatioCalculation() {
            cache.put("a.json", successResult());
            cache.get("a.json");       // hit
            cache.get("missing.json"); // miss
            assertEquals(0.5, cache.getHitRatio(), 1e-9);
        }

        @Test
        @DisplayName("hitRatio is 1.0 when all lookups are hits")
        void hitRatioAllHits() {
            cache.put("a.json", successResult());
            cache.get("a.json");
            cache.get("a.json");
            assertEquals(1.0, cache.getHitRatio(), 1e-9);
        }
    }

    @Nested
    @DisplayName("LRU Eviction")
    class EvictionTests {

        @Test
        @DisplayName("does not evict when under capacity")
        void noEvictionUnderCapacity() {
            cache.put("a.json", successResult());
            cache.put("b.json", successResult());
            assertEquals(0, cache.getEvictions());
            assertEquals(2, cache.size());
        }

        @Test
        @DisplayName("evicts oldest-accessed entry when capacity exceeded")
        void evictsLruEntry() {
            // Fill to capacity=3
            cache.put("a.json", successResult());
            cache.put("b.json", successResult());
            cache.put("c.json", successResult());

            // Access "a" to make it recently used; "b" becomes LRU
            cache.get("a.json");

            // Adding 4th entry should evict "b" (LRU)
            cache.put("d.json", successResult());

            assertEquals(3, cache.size());
            assertEquals(1, cache.getEvictions());
            assertTrue(cache.containsKey("a.json"), "a should still be present (recently accessed)");
            assertFalse(cache.containsKey("b.json"), "b should have been evicted (LRU)");
        }

        @Test
        @DisplayName("eviction counter increments for each evicted entry")
        void evictionCounterIncrements() {
            cache.put("a.json", successResult());
            cache.put("b.json", successResult());
            cache.put("c.json", successResult());
            cache.put("d.json", successResult()); // evicts a
            cache.put("e.json", successResult()); // evicts b
            assertEquals(2, cache.getEvictions());
        }
    }

    @Nested
    @DisplayName("invalidate() and clear()")
    class InvalidationTests {

        @Test
        @DisplayName("invalidate() removes specific entry")
        void invalidateRemovesEntry() {
            cache.put("scan.json", successResult());
            cache.invalidate("scan.json");
            assertFalse(cache.containsKey("scan.json"));
            assertEquals(0, cache.size());
        }

        @Test
        @DisplayName("clear() removes all entries and resets stats")
        void clearResetsEverything() {
            cache.put("a.json", successResult());
            cache.put("b.json", successResult());
            cache.get("a.json"); // 1 hit
            cache.get("x.json"); // 1 miss

            cache.clear();

            assertEquals(0, cache.size());
            assertEquals(0, cache.getHitCount());
            assertEquals(0, cache.getMissCount());
            assertEquals(0, cache.getEvictions());
        }
    }

    @Nested
    @DisplayName("Thread safety")
    class ConcurrencyTests {

        /**
         * Fires 20 threads each doing 50 puts + 50 gets concurrently.
         * Test passes if no exceptions are thrown and final state is consistent.
         * Repeated 3× to increase confidence under varying scheduler orderings.
         */
        @RepeatedTest(3)
        @DisplayName("handles concurrent puts and gets without corruption")
        void concurrentPutsAndGets() throws InterruptedException {
            MetadataCache bigCache = new MetadataCache(500);
            int threads   = 20;
            int opsPerThread = 50;

            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch doneLatch  = new CountDownLatch(threads);
            AtomicInteger errors = new AtomicInteger(0);

            for (int t = 0; t < threads; t++) {
                int threadId = t;
                pool.submit(() -> {
                    try {
                        startLatch.await(); // all threads start simultaneously
                        for (int i = 0; i < opsPerThread; i++) {
                            String key = "file_" + (threadId * opsPerThread + i) + ".json";
                            bigCache.put(key, ProcessingResult.builder()
                                    .status(ProcessingResult.Status.SUCCESS)
                                    .processingThread(Thread.currentThread().getName())
                                    .build());
                            bigCache.get(key);
                        }
                    } catch (Exception e) {
                        errors.incrementAndGet();
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            startLatch.countDown(); // release all threads at once
            assertTrue(doneLatch.await(10, TimeUnit.SECONDS), "Test timed out");
            pool.shutdown();

            assertEquals(0, errors.get(), "Unexpected exceptions during concurrent access");
            assertTrue(bigCache.size() <= 500);
            assertTrue(bigCache.getHitCount() + bigCache.getMissCount() > 0);
        }
    }
}
