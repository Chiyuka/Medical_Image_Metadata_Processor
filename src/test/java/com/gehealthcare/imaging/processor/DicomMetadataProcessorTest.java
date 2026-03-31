package com.gehealthcare.imaging.processor;

import com.gehealthcare.imaging.cache.MetadataCache;
import com.gehealthcare.imaging.model.DicomMetadata;
import com.gehealthcare.imaging.model.ProcessingResult;
import com.gehealthcare.imaging.model.ProcessingResult.Status;
import com.gehealthcare.imaging.parser.MetadataParseException;
import com.gehealthcare.imaging.parser.MetadataParser;
import com.gehealthcare.imaging.parser.ParserFactory;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("DicomMetadataProcessor")
class DicomMetadataProcessorTest {

    // --- Test doubles / helpers ---

    private MetadataParser mockParser;
    private ParserFactory  mockFactory;
    private MetadataCache  cache;
    private DicomMetadataProcessor processor;

    private static DicomMetadata buildMetadata(String patientId, String modality) {
        return DicomMetadata.builder()
                .patientId(patientId)
                .patientName("Test^Patient")
                .studyInstanceUid("1.2.3." + patientId)
                .modality(modality)
                .rows(512).columns(512)
                .studyDate(LocalDate.of(2024, 1, 1))
                .sourceFile(patientId + ".json")
                .build();
    }

    private Path resource(String name) throws URISyntaxException {
        var url = getClass().getClassLoader().getResource(name);
        assertNotNull(url, "Resource not found: " + name);
        return Paths.get(url.toURI());
    }

    @BeforeEach
    void setUp() {
        mockParser  = mock(MetadataParser.class);
        mockFactory = mock(ParserFactory.class);
        cache       = new MetadataCache(10);

        when(mockParser.supports(any())).thenReturn(true);
        when(mockFactory.getParser(any())).thenReturn(mockParser);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        processor = new DicomMetadataProcessor(executor, cache, mockFactory);
    }

    @AfterEach
    void tearDown() {
        processor.close();
    }

    // =========================================================================
    // processOne() — single file processing
    // =========================================================================

    @Nested
    @DisplayName("processOne() — single-file behaviour")
    class ProcessOneTests {

        @Test
        @DisplayName("returns SUCCESS result with correct metadata on happy path")
        void happyPath() throws Exception {
            DicomMetadata meta = buildMetadata("P001", "CT");
            when(mockParser.parse(any())).thenReturn(meta);

            ProcessingResult result = processor.processOne(Path.of("P001.json"));

            assertEquals(Status.SUCCESS, result.getStatus());
            assertSame(meta, result.getMetadata());
            assertFalse(result.isFailed());
            assertNotNull(result.getHints());
        }

        @Test
        @DisplayName("returns FAILED result when parser throws IOException")
        void ioExceptionYieldsFailed() throws Exception {
            when(mockParser.parse(any())).thenThrow(new IOException("disk error"));

            ProcessingResult result = processor.processOne(Path.of("broken.json"));

            assertEquals(Status.FAILED, result.getStatus());
            assertTrue(result.getErrorMessage().contains("disk error"));
        }

        @Test
        @DisplayName("returns FAILED result when parser throws MetadataParseException")
        void parseExceptionYieldsFailed() throws Exception {
            when(mockParser.parse(any())).thenThrow(
                    new MetadataParseException("bad field", "broken.json"));

            ProcessingResult result = processor.processOne(Path.of("broken.json"));

            assertEquals(Status.FAILED, result.getStatus());
            assertTrue(result.getErrorMessage().contains("bad field"));
        }

        @Test
        @DisplayName("returns FAILED result when no parser supports the file type")
        void unsupportedFormatYieldsFailed() {
            when(mockFactory.getParser(any()))
                    .thenThrow(new UnsupportedOperationException("No parser for .dcm"));

            ProcessingResult result = processor.processOne(Path.of("scan.dcm"));

            assertEquals(Status.FAILED, result.getStatus());
            assertTrue(result.getErrorMessage().contains("Unsupported format"));
        }

        @Test
        @DisplayName("stores successful result in cache")
        void successStoresInCache() throws Exception {
            DicomMetadata meta = buildMetadata("P002", "MRI");
            when(mockParser.parse(any())).thenReturn(meta);

            processor.processOne(Path.of("P002.json"));

            assertTrue(cache.containsKey("P002.json"));
        }

        @Test
        @DisplayName("does NOT store failed result in cache")
        void failureNotCached() throws Exception {
            when(mockParser.parse(any())).thenThrow(new IOException("fail"));

            processor.processOne(Path.of("bad.json"));

            assertFalse(cache.containsKey("bad.json"));
        }

        @Test
        @DisplayName("records processing thread name in result")
        void recordsThreadName() throws Exception {
            DicomMetadata meta = buildMetadata("P003", "CT");
            when(mockParser.parse(any())).thenReturn(meta);

            ProcessingResult result = processor.processOne(Path.of("P003.json"));

            assertNotNull(result.getProcessingThread());
            assertFalse(result.getProcessingThread().isBlank());
        }
    }

    // =========================================================================
    // Cache behaviour
    // =========================================================================

    @Nested
    @DisplayName("Caching behaviour")
    class CachingTests {

        @Test
        @DisplayName("returns CACHED result on second call for same file")
        void secondCallReturnsCached() throws Exception {
            DicomMetadata meta = buildMetadata("P010", "CT");
            when(mockParser.parse(any())).thenReturn(meta);

            // First call — populates cache
            ProcessingResult first = processor.processOne(Path.of("P010.json"));
            assertEquals(Status.SUCCESS, first.getStatus());

            // Second call — should hit cache
            ProcessingResult second = processor.processOne(Path.of("P010.json"));
            assertEquals(Status.CACHED, second.getStatus());

            // Parser should only be called once
            verify(mockParser, times(1)).parse(any());
        }

        @Test
        @DisplayName("cache hit ratio improves on repeated processing")
        void hitRatioImproves() throws Exception {
            DicomMetadata meta = buildMetadata("P011", "PET");
            when(mockParser.parse(any())).thenReturn(meta);

            processor.processOne(Path.of("P011.json")); // miss
            processor.processOne(Path.of("P011.json")); // hit
            processor.processOne(Path.of("P011.json")); // hit

            // 2 hits out of 3 total lookups
            assertEquals(2, cache.getHitCount());
            assertTrue(cache.getHitRatio() > 0.5);
        }
    }

    // =========================================================================
    // processBatch() — multi-threaded batch
    // =========================================================================

    @Nested
    @DisplayName("processBatch() — parallel processing")
    class BatchTests {

        @Test
        @DisplayName("returns one result per input file in same order")
        void resultOrderMatchesInput() throws Exception {
            when(mockParser.parse(any()))
                    .thenReturn(buildMetadata("P100", "CT"))
                    .thenReturn(buildMetadata("P101", "MRI"))
                    .thenReturn(buildMetadata("P102", "PET"));

            List<Path> files = List.of(
                    Path.of("P100.json"),
                    Path.of("P101.json"),
                    Path.of("P102.json")
            );

            List<ProcessingResult> results = processor.processBatch(files);

            assertEquals(3, results.size());
            assertEquals("CT",  results.get(0).getMetadata().getModality());
            assertEquals("MRI", results.get(1).getMetadata().getModality());
            assertEquals("PET", results.get(2).getMetadata().getModality());
        }

        @Test
        @DisplayName("processes empty batch without error")
        void emptyBatch() {
            List<ProcessingResult> results = processor.processBatch(List.of());
            assertTrue(results.isEmpty());
        }

        @Test
        @DisplayName("throws IllegalArgumentException for null input")
        void nullInputThrows() {
            assertThrows(IllegalArgumentException.class,
                    () -> processor.processBatch(null));
        }

        @Test
        @DisplayName("one failed file does not prevent other files from succeeding")
        void failureIsolation() throws Exception {
            when(mockParser.parse(argThat(p -> p.toString().contains("good"))))
                    .thenReturn(buildMetadata("P200", "CT"));
            when(mockParser.parse(argThat(p -> p.toString().contains("bad"))))
                    .thenThrow(new IOException("disk fail"));

            List<ProcessingResult> results = processor.processBatch(List.of(
                    Path.of("good.json"),
                    Path.of("bad.json"),
                    Path.of("good2.json")
            ));

            assertEquals(3, results.size());
            // At least one success and exactly one failure
            long failures = results.stream().filter(ProcessingResult::isFailed).count();
            assertEquals(1, failures);
        }

        @Test
        @DisplayName("processes a large batch entirely — stress test with real files")
        void largeBatchWithRealFiles() throws Exception {
            // Point to actual test-resource JSON so we test the real parser pipeline
            Path validFile = resource("valid_ct.json");
            List<Path> batch = java.util.Collections.nCopies(10, validFile);

            // Use a real processor (real parser, real threads) for integration coverage
            try (DicomMetadataProcessor realProcessor = new DicomMetadataProcessor(4, 20)) {
                List<ProcessingResult> results = realProcessor.processBatch(batch);
                assertEquals(10, results.size());

                long successes = results.stream().filter(ProcessingResult::isSuccess).count();
                // First one is SUCCESS, remaining 9 should be CACHED
                assertEquals(10, successes, "All 10 should succeed (1 fresh + 9 cached)");
            }
        }

        @Test
        @DisplayName("batch result is summarised correctly by BatchProcessingReport")
        void batchReport() throws Exception {
            when(mockParser.parse(any()))
                    .thenReturn(buildMetadata("P300", "CT"))
                    .thenReturn(buildMetadata("P301", "MRI"))
                    .thenThrow(new IOException("fail"));

            List<ProcessingResult> results = processor.processBatch(List.of(
                    Path.of("p300.json"),
                    Path.of("p301.json"),
                    Path.of("p302_bad.json")
            ));

            BatchProcessingReport report = BatchProcessingReport.from(results);

            assertEquals(3, report.totalFiles());
            assertEquals(2, report.succeeded());
            assertEquals(1, report.failed());
            assertTrue(report.successRate() > 60.0);
        }
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Nested
    @DisplayName("Lifecycle (close/shutdown)")
    class LifecycleTests {

        @Test
        @DisplayName("close() can be called multiple times without error")
        void closeIsIdempotent() {
            assertDoesNotThrow(() -> {
                processor.close();
                processor.close(); // second call — should not throw
            });
        }

        @Test
        @DisplayName("AutoCloseable — works correctly in try-with-resources")
        void tryWithResources() throws Exception {
            try (DicomMetadataProcessor p = new DicomMetadataProcessor(2, 5)) {
                when(mockParser.parse(any())).thenReturn(buildMetadata("P999", "CT"));
                // Just verify it compiles and runs correctly
                assertNotNull(p.getCache());
            }
            // If we reach here, close() was called without exception
        }
    }
}
