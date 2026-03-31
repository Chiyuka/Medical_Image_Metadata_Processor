package com.gehealthcare.imaging;

import com.gehealthcare.imaging.model.ProcessingResult;
import com.gehealthcare.imaging.processor.BatchProcessingReport;
import com.gehealthcare.imaging.processor.DicomMetadataProcessor;

import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Demo entry point — loads all sample JSON files from resources and
 * runs them through the parallel processor twice (second pass tests caching).
 */
public class Application {

    private static final Logger LOG = Logger.getLogger(Application.class.getName());
    private static final int THREADS       = 4;
    private static final int CACHE_SIZE    = 50;

    public static void main(String[] args) throws Exception {
        System.out.println("=== GE HealthCare — Medical Image Metadata Processor ===\n");

        List<Path> sampleFiles = loadSampleFiles();
        System.out.printf("Found %d sample files.%n%n", sampleFiles.size());

        try (DicomMetadataProcessor processor = new DicomMetadataProcessor(THREADS, CACHE_SIZE)) {

            // --- First pass: all cache misses ---
            System.out.println("--- Pass 1: Processing (cold cache) ---");
            List<ProcessingResult> pass1 = processor.processBatch(sampleFiles);
            printResults(pass1);
            System.out.println("\nCache state: " + processor.getCache());

            // --- Second pass: all cache hits ---
            System.out.println("\n--- Pass 2: Re-processing (warm cache) ---");
            List<ProcessingResult> pass2 = processor.processBatch(sampleFiles);
            printResults(pass2);
            System.out.println("\nCache state: " + processor.getCache());

            // --- Report ---
            BatchProcessingReport report = BatchProcessingReport.from(pass1);
            System.out.println("\n--- Batch Report ---");
            System.out.println(report);
        }

        System.out.println("\nDone. ExecutorService shut down cleanly.");
    }

    private static List<Path> loadSampleFiles() throws Exception {
        URL samplesUrl = Application.class.getClassLoader().getResource("samples");
        if (samplesUrl == null) throw new IllegalStateException("samples/ resource directory not found");
        Path samplesDir = Paths.get(samplesUrl.toURI());
        try (Stream<Path> stream = Files.list(samplesDir)) {
            return stream.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
    }

    private static void printResults(List<ProcessingResult> results) {
        for (ProcessingResult r : results) {
            if (r.isSuccess()) {
                var m = r.getMetadata();
                var h = r.getHints();
                System.out.printf("  ✓ [%s] %s | Patient: %s | %dx%d px | W/L: %d/%d | %s | %dms%n",
                        r.isCached() ? "CACHED" : "NEW",
                        m.getModality(), m.getPatientName(),
                        m.getRows(), m.getColumns(),
                        h.windowWidth(), h.windowCenter(),
                        h.renderingPreset(), r.getProcessingTimeMs());
            } else {
                System.out.printf("  ✗ FAILED: %s%n", r.getErrorMessage());
            }
        }
    }
}
