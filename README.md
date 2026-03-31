# Medical Image Metadata Processor

A backend Java application demonstrating **OOP**, **multi-threading**, and **custom data structures** in the context of medical imaging — built as a portfolio project targeting the GE HealthCare Advanced Visualization team.

The system simulates a high-speed DICOM metadata pipeline: it reads mock scan metadata from JSON files in parallel, derives modality-specific visualization hints (window/level presets, rendering profiles), and caches results with a custom LRU cache to avoid redundant processing.

---

## Table of Contents

- [Features](#features)
- [Architecture](#architecture)
- [Project Structure](#project-structure)
- [Design Patterns & Key Decisions](#design-patterns--key-decisions)
- [Multi-Threading Model](#multi-threading-model)
- [LRU Cache Implementation](#lru-cache-implementation)
- [Getting Started](#getting-started)
- [Running the Tests](#running-the-tests)
- [Sample Output](#sample-output)
- [DICOM Background](#dicom-background)
- [Extending the Project](#extending-the-project)

---

## Features

| Feature | Implementation |
|---|---|
| Parallel file processing | `ExecutorService` fixed thread pool |
| Mock DICOM metadata parsing | `JsonMetadataParser` via Jackson |
| Pluggable parser strategy | `MetadataParser` interface + `ParserFactory` |
| LRU result caching | Custom `MetadataCache` (`LinkedHashMap` + `synchronized`) |
| Modality-specific viz hints | `VisualizationHints.forModality()` — CT, MRI, PET, X-Ray, US |
| Batch summary reporting | `BatchProcessingReport` using Java Streams |
| Full unit test coverage | JUnit 5 + Mockito — ~60 test cases across 7 test classes |
| Graceful shutdown | `AutoCloseable` processor, try-with-resources safe |

---

## Architecture

```
                        ┌─────────────────────────────────────┐
                        │         Application (main)          │
                        │   loads sample files from /resources │
                        └──────────────┬──────────────────────┘
                                       │ List<Path>
                                       ▼
                        ┌─────────────────────────────────────┐
                        │      DicomMetadataProcessor         │
                        │                                     │
                        │  ┌──────────────────────────────┐  │
                        │  │  ExecutorService (4 threads)  │  │
                        │  │  Future<ProcessingResult> × N │  │
                        │  └──────────────┬───────────────┘  │
                        │                 │ per file          │
                        │         ┌───────▼────────┐         │
                        │         │  Cache check   │         │
                        │         │  MetadataCache │ HIT ──► return CACHED
                        │         └───────┬────────┘         │
                        │              MISS                   │
                        │         ┌───────▼────────┐         │
                        │         │  ParserFactory │         │
                        │         └───────┬────────┘         │
                        │         ┌───────▼────────┐         │
                        │         │JsonMetadataParser│        │
                        │         └───────┬────────┘         │
                        │         ┌───────▼────────┐         │
                        │         │VisualizationHints│        │
                        │         └───────┬────────┘         │
                        │         ┌───────▼────────┐         │
                        │         │ cache.put(...)  │         │
                        │         └───────┬────────┘         │
                        │                 │                   │
                        └─────────────────┼───────────────────┘
                                          │ List<ProcessingResult>
                                          ▼
                        ┌─────────────────────────────────────┐
                        │        BatchProcessingReport        │
                        │   totals · modality breakdown · %   │
                        └─────────────────────────────────────┘
```

---

## Project Structure

```
medical-image-processor/
├── pom.xml
└── src/
    ├── main/
    │   ├── java/com/gehealthcare/imaging/
    │   │   ├── Application.java
    │   │   ├── model/
    │   │   │   ├── DicomMetadata.java          # Immutable domain object
    │   │   │   └── ProcessingResult.java       # Output DTO + VisualizationHints
    │   │   ├── parser/
    │   │   │   ├── MetadataParser.java         # Strategy interface
    │   │   │   ├── JsonMetadataParser.java     # Jackson implementation
    │   │   │   ├── ParserFactory.java          # Format selector
    │   │   │   └── MetadataParseException.java # Typed domain exception
    │   │   ├── cache/
    │   │   │   └── MetadataCache.java          # LRU cache with stats
    │   │   └── processor/
    │   │       ├── DicomMetadataProcessor.java # Core parallel processor
    │   │       └── BatchProcessingReport.java  # Summary statistics
    │   └── resources/
    │       └── samples/
    │           ├── ct_chest_001.json
    │           ├── mri_brain_002.json
    │           └── pet_wholebody_003.json
    └── test/
        ├── java/com/gehealthcare/imaging/
        │   ├── model/
        │   │   ├── DicomMetadataTest.java
        │   │   └── ProcessingResultTest.java
        │   ├── parser/
        │   │   ├── JsonMetadataParserTest.java
        │   │   └── ParserFactoryTest.java
        │   ├── cache/
        │   │   └── MetadataCacheTest.java
        │   └── processor/
        │       ├── DicomMetadataProcessorTest.java
        │       └── BatchProcessingReportTest.java
        └── resources/
            ├── valid_ct.json
            ├── missing_patient_id.json
            └── negative_rows.json
```

---

## Design Patterns & Key Decisions

### Builder Pattern — `DicomMetadata`
DICOM objects carry 15+ fields, many of which are optional. A telescoping constructor approach would be unreadable and error-prone. The Builder:
- Enforces required fields at construction time with clear error messages
- Produces immutable objects (all fields are `final`) — safe to share across threads
- Reads naturally at the call site: `.modality("CT").rows(512).columns(512)`

### Strategy Pattern — `MetadataParser` / `ParserFactory`
The processor depends on the `MetadataParser` **interface**, not on `JsonMetadataParser` directly. This means:
- Adding XML, binary DICOM, or HL7 support requires zero changes to `DicomMetadataProcessor`
- Parsers can be swapped in tests via constructor injection without touching production code
- `ParserFactory` acts as a lightweight Chain of Responsibility: parsers self-report whether they `supports()` a given file

### Records — `VisualizationHints`, `BatchProcessingReport`
Java 16+ records are used for pure data carriers with no behaviour. They give `equals`, `hashCode`, `toString`, and accessor methods for free, and signal to readers that these types are transparent data containers.

### `AutoCloseable` — `DicomMetadataProcessor`
The processor owns an `ExecutorService`, which holds OS threads. Implementing `AutoCloseable` ensures the pool is always shut down — even if an exception is thrown — when used in try-with-resources. This is one of the most common resource-leak bugs in multi-threaded Java and a frequent interview topic.

---

## Multi-Threading Model

```java
// Fixed pool — bounded memory, predictable behaviour under load
ExecutorService executor = Executors.newFixedThreadPool(threadCount);

// Each file becomes an independent Callable — failures are isolated
List<Future<ProcessingResult>> futures = filePaths.stream()
    .map(path -> executor.submit(() -> processOne(path)))
    .toList();

// Barrier: block until all futures complete, preserving order
for (Future<ProcessingResult> f : futures) {
    results.add(f.get());
}
```

**Why a fixed pool over virtual threads?**
Medical imaging is CPU-bound (pixel processing, decompression). A fixed pool prevents unbounded thread creation if 10,000 files arrive simultaneously. Virtual threads are ideal for I/O-bound work; for compute-heavy pipelines a bounded pool sized to `Runtime.getRuntime().availableProcessors()` is more appropriate.

**Why `Future.get()` over `CompletableFuture`?**
`Future.get()` with an ordered list preserves result ordering, which matters when the caller expects results to correspond to their input files. For a fire-and-forget pipeline, `CompletableFuture.allOf()` would be preferable.

---

## LRU Cache Implementation

The cache is backed by a `LinkedHashMap` with `accessOrder = true`, wrapped in `Collections.synchronizedMap`:

```java
new LinkedHashMap<>(capacity, 0.75f, /* accessOrder= */ true) {
    @Override
    protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
        boolean evict = size() > maxCapacity;
        if (evict) evictions.incrementAndGet();
        return evict;
    }
}
```

**Why not `ConcurrentHashMap`?**
`ConcurrentHashMap` provides excellent concurrent read performance but has no element ordering — making LRU eviction impossible without an external data structure. The synchronized `LinkedHashMap` sacrifices some concurrency for correctness and simplicity. In a production system at GE scale, [Caffeine](https://github.com/ben-manes/caffeine) (Window TinyLFU algorithm, lock-free) would be the right choice.

**Statistics** are tracked with `AtomicLong` counters — lock-free increment operations that don't add contention to the main synchronized block.

| Metric | Method |
|---|---|
| Cache hits | `getHitCount()` |
| Cache misses | `getMissCount()` |
| LRU evictions | `getEvictions()` |
| Hit ratio (0.0–1.0) | `getHitRatio()` |

---

## Getting Started

### Prerequisites
- Java 17+ (`java -version`)
- Apache Maven 3.8+ (`mvn -version`)

### Build
```bash
mvn compile
```

### Run the demo application
```bash
mvn exec:java -Dexec.mainClass="com.gehealthcare.imaging.Application"
```

The demo runs the sample files through the processor **twice** — the first pass warms the cache (all `NEW`), the second pass demonstrates cache hits (all `CACHED`).

---

## Running the Tests

```bash
# Run all tests
mvn test

# Run a specific test class
mvn test -Dtest=MetadataCacheTest

# Run with verbose output
mvn test -Dsurefire.useFile=false
```

### Test coverage summary

| Class | Tests | What's covered |
|---|---|---|
| `DicomMetadataTest` | 10 | Builder validation, computed properties, equals/hashCode |
| `ProcessingResultTest` | 9 | Status helpers, `VisualizationHints` presets per modality |
| `JsonMetadataParserTest` | 10 | Happy path, all error cases, `supports()` detection |
| `ParserFactoryTest` | 4 | Format routing, unknown extension, mock injection |
| `MetadataCacheTest` | 15 | Put/get, stats, LRU eviction, concurrent stress test |
| `DicomMetadataProcessorTest` | 14 | Single file, caching, batch ordering, failure isolation |
| `BatchProcessingReportTest` | 7 | Counting, success rate, modality grouping |

The concurrency test in `MetadataCacheTest` launches 20 threads simultaneously using a `CountDownLatch` barrier and repeats 3× (`@RepeatedTest(3)`) to catch race conditions under varying thread scheduler orderings.

---

## Sample Output

```
=== GE HealthCare — Medical Image Metadata Processor ===

Found 3 sample files.

--- Pass 1: Processing (cold cache) ---
  ✓ [NEW] CT  | Patient: Kovacs^Istvan | 512x512 px | W/L: 400/40  | CT_SOFT_TISSUE | 12ms
  ✓ [NEW] MRI | Patient: Nagy^Eva      | 256x256 px | W/L: 1000/500| MR_BRAIN       | 9ms
  ✓ [NEW] PET | Patient: Horvath^Peter | 200x200 px | W/L: 32767/0 | PET_STANDARD   | 8ms

Cache state: MetadataCache{size=3/50, hits=0, misses=3, evictions=0, hitRatio=0.0%}

--- Pass 2: Re-processing (warm cache) ---
  ✓ [CACHED] CT  | Patient: Kovacs^Istvan | 512x512 px | W/L: 400/40  | CT_SOFT_TISSUE | 0ms
  ✓ [CACHED] MRI | Patient: Nagy^Eva      | 256x256 px | W/L: 1000/500| MR_BRAIN       | 0ms
  ✓ [CACHED] PET | Patient: Horvath^Peter | 200x200 px | W/L: 32767/0 | PET_STANDARD   | 0ms

Cache state: MetadataCache{size=3/50, hits=3, misses=3, evictions=0, hitRatio=50.0%}

--- Batch Report ---
BatchReport{total=3, ok=3, cached=3, failed=0, successRate=100.0%, totalMs=29, modalities={CT=1, MRI=1, PET=1}}

Done. ExecutorService shut down cleanly.
```

---

## DICOM Background

[DICOM](https://www.dicomstandard.org/) (Digital Imaging and Communications in Medicine) is the international standard for medical imaging. Real DICOM files are binary with a header of tagged attribute groups, e.g.:
- `(0010,0020)` → Patient ID
- `(0008,0060)` → Modality (CT, MRI, PET…)
- `(0028,0010)` / `(0028,0011)` → Rows / Columns
- `(0020,000D)` → Study Instance UID (globally unique study identifier)

This project mocks those fields as JSON for portability. In a production GE system the parser would use a library like [dcm4che](https://github.com/dcm4che/dcm4che) to read real `.dcm` binary files.

**Window/Level (W/L)** is a contrast adjustment applied to grayscale medical images before display. A CT chest scan at W=400/L=40 makes soft tissue visible; W=1500/L=-500 reveals lung detail. The `VisualizationHints` class encodes the standard presets for each modality.

---

## Extending the Project

| Goal | How |
|---|---|
| Add XML support | Implement `MetadataParser`, register in `ParserFactory` — zero changes elsewhere |
| Add real DICOM binary parsing | Same: implement the interface using `dcm4che` |
| Upgrade to high-throughput cache | Replace `MetadataCache` internals with [Caffeine](https://github.com/ben-manes/caffeine) |
| Expose as a REST API | Wrap `DicomMetadataProcessor` in a Spring Boot `@Service` |
| Persist results | Add a `ResultRepository` interface; implement with JPA or Redis |
| Add image pixel processing | Extend `ProcessingResult` with a `PixelStatistics` record |