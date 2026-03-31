package com.gehealthcare.imaging.processor;

import com.gehealthcare.imaging.cache.MetadataCache;
import com.gehealthcare.imaging.model.DicomMetadata;
import com.gehealthcare.imaging.model.ProcessingResult;
import com.gehealthcare.imaging.model.ProcessingResult.Status;
import com.gehealthcare.imaging.model.ProcessingResult.VisualizationHints;
import com.gehealthcare.imaging.parser.MetadataParser;
import com.gehealthcare.imaging.parser.MetadataParseException;
import com.gehealthcare.imaging.parser.ParserFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Core pipeline component: processes a list of DICOM metadata files in parallel
 * using a fixed thread pool, caching results to avoid redundant work.
 *
 * <h3>Multi-threading design</h3>
 * <ul>
 *   <li>Uses {@link ExecutorService} (fixed thread pool) so the number of threads is
 *       bounded — critical in a medical imaging context where memory per thread matters.</li>
 *   <li>Each file is submitted as an independent {@link Callable} returning a
 *       {@link ProcessingResult}. Failures in one file don't abort others.</li>
 *   <li>Results are collected via {@link Future#get()}, so the caller blocks until all
 *       files in the batch are complete (barrier synchronisation).</li>
 *   <li>The {@link ExecutorService} is shut down gracefully via {@link #close()},
 *       implementing {@link AutoCloseable} for try-with-resources.</li>
 * </ul>
 *
 * <h3>Caching</h3>
 * Before submitting a file to the thread pool, the processor checks {@link MetadataCache}.
 * A cache hit returns immediately with {@link Status#CACHED}, avoiding parse + I/O entirely.
 *
 * <h3>Thread safety</h3>
 * {@code processBatch} may be called from multiple threads simultaneously; the
 * {@link MetadataCache} and {@link ParserFactory} are both thread-safe.
 */
public class DicomMetadataProcessor implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(DicomMetadataProcessor.class.getName());

    private final ExecutorService executor;
    private final MetadataCache cache;
    private final ParserFactory parserFactory;

    /**
     * Creates a processor with a fixed pool of {@code threadCount} worker threads.
     *
     * @param threadCount   number of parallel worker threads (typically #CPU cores)
     * @param cacheCapacity max entries in the LRU result cache
     */
    public DicomMetadataProcessor(int threadCount, int cacheCapacity) {
        this(
            Executors.newFixedThreadPool(threadCount, r -> {
                Thread t = new Thread(r, "dicom-worker-" + System.nanoTime());
                t.setDaemon(true);
                return t;
            }),
            new MetadataCache(cacheCapacity),
            new ParserFactory()
        );
    }

    /**
     * Full constructor for dependency injection (used in tests).
     */
    public DicomMetadataProcessor(ExecutorService executor,
                                  MetadataCache cache,
                                  ParserFactory parserFactory) {
        this.executor      = executor;
        this.cache         = cache;
        this.parserFactory = parserFactory;
    }

    /**
     * Processes a batch of metadata files in parallel and returns one result per file.
     * Results are in the same order as the input list.
     *
     * @param filePaths list of paths to process; must not be null or contain nulls
     * @return ordered list of {@link ProcessingResult}; never null, same size as input
     */
    public List<ProcessingResult> processBatch(List<Path> filePaths) {
        if (filePaths == null) throw new IllegalArgumentException("filePaths must not be null");

        LOG.info(() -> String.format("Starting batch: %d files, pool=%s",
                filePaths.size(), executor));

        // Submit one Callable per file
        List<Future<ProcessingResult>> futures = new ArrayList<>(filePaths.size());
        for (Path path : filePaths) {
            futures.add(executor.submit(() -> processOne(path)));
        }

        // Harvest results — preserve order, capture individual failures
        List<ProcessingResult> results = new ArrayList<>(filePaths.size());
        for (int i = 0; i < futures.size(); i++) {
            Path path = filePaths.get(i);
            try {
                results.add(futures.get(i).get());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                results.add(failResult(null, path, "Interrupted waiting for result"));
            } catch (ExecutionException e) {
                // Unexpected unchecked exception inside the task
                LOG.log(Level.SEVERE, "Unexpected error processing " + path, e.getCause());
                results.add(failResult(null, path, "Unexpected error: " + e.getCause().getMessage()));
            }
        }

        LOG.info(() -> String.format("Batch complete. Cache state: %s", cache));
        return results;
    }

    /**
     * Processes a single file: checks cache first, then parses and derives hints.
     * All checked exceptions are caught and returned as {@link Status#FAILED} results.
     */
    ProcessingResult processOne(Path filePath) {
        String fileName = filePath.getFileName().toString();
        long startMs = System.currentTimeMillis();

        // --- Cache check ---
        var cached = cache.get(fileName);
        if (cached.isPresent()) {
            LOG.fine(() -> "Cache HIT: " + fileName);
            return cached.get();
        }

        LOG.fine(() -> "Cache MISS — parsing: " + fileName + " on " + Thread.currentThread().getName());

        // --- Parse ---
        DicomMetadata metadata;
        try {
            MetadataParser parser = parserFactory.getParser(filePath);
            metadata = parser.parse(filePath);
        } catch (IOException e) {
            return failResult(null, filePath, "I/O error: " + e.getMessage());
        } catch (MetadataParseException e) {
            return failResult(null, filePath, "Parse error: " + e.getMessage());
        } catch (UnsupportedOperationException e) {
            return failResult(null, filePath, "Unsupported format: " + e.getMessage());
        }

        // --- Derive visualization hints ---
        VisualizationHints hints = VisualizationHints.forModality(metadata.getModality());

        long elapsed = System.currentTimeMillis() - startMs;
        ProcessingResult result = ProcessingResult.builder()
                .metadata(metadata)
                .hints(hints)
                .status(Status.SUCCESS)
                .processingTimeMs(elapsed)
                .processingThread(Thread.currentThread().getName())
                .build();

        // --- Store in cache ---
        cache.put(fileName, result);

        LOG.info(() -> String.format("Processed '%s' [%s] in %dms on thread '%s'",
                fileName, metadata.getModality(), elapsed, Thread.currentThread().getName()));

        return result;
    }

    // --- Accessors ---

    public MetadataCache getCache() { return cache; }

    // --- Lifecycle ---

    /**
     * Gracefully shuts down the thread pool. Waits up to 30 s for in-flight tasks.
     * Implements {@link AutoCloseable} so this can be used in try-with-resources.
     */
    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
                LOG.warning("Executor did not terminate within 30s — forcing shutdown");
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }

    // --- Private helpers ---

    private ProcessingResult failResult(DicomMetadata metadata, Path filePath, String reason) {
        LOG.warning(() -> "FAILED processing '" + filePath.getFileName() + "': " + reason);
        return ProcessingResult.builder()
                .metadata(metadata)
                .status(Status.FAILED)
                .errorMessage(reason)
                .processingThread(Thread.currentThread().getName())
                .build();
    }
}
