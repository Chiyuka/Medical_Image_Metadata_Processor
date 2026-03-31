package com.gehealthcare.imaging.processor;

import com.gehealthcare.imaging.model.ProcessingResult;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Immutable summary report for a completed batch run.
 * Demonstrates Java Streams and record patterns for clean data aggregation.
 */
public record BatchProcessingReport(
        int totalFiles,
        int succeeded,
        int failed,
        int fromCache,
        long totalProcessingTimeMs,
        Map<String, Long> countByModality,
        List<String> failedFiles
) {
    public static BatchProcessingReport from(List<ProcessingResult> results) {
        int succeeded = 0, failed = 0, fromCache = 0;
        long totalMs = 0;

        for (ProcessingResult r : results) {
            if (r.isFailed())       failed++;
            else if (r.isCached())  fromCache++;
            else                    succeeded++;
            totalMs += r.getProcessingTimeMs();
        }

        Map<String, Long> byModality = results.stream()
                .filter(ProcessingResult::isSuccess)
                .filter(r -> r.getMetadata() != null)
                .collect(Collectors.groupingBy(
                        r -> r.getMetadata().getModality(),
                        Collectors.counting()));

        List<String> failedFiles = results.stream()
                .filter(ProcessingResult::isFailed)
                .filter(r -> r.getMetadata() != null)
                .map(r -> r.getMetadata().getSourceFile())
                .collect(Collectors.toList());

        return new BatchProcessingReport(results.size(), succeeded, failed,
                fromCache, totalMs, byModality, failedFiles);
    }

    public double successRate() {
        return totalFiles == 0 ? 0.0 : (double)(succeeded + fromCache) / totalFiles * 100;
    }

    @Override
    public String toString() {
        return String.format(
                "BatchReport{total=%d, ok=%d, cached=%d, failed=%d, successRate=%.1f%%, totalMs=%d, modalities=%s}",
                totalFiles, succeeded, fromCache, failed, successRate(), totalProcessingTimeMs, countByModality);
    }
}
