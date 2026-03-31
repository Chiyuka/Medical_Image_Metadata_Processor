package com.gehealthcare.imaging.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Represents the fully-processed result for a single DICOM metadata file.
 *
 * <p>Contains the original metadata, derived visualization hints (e.g. window/level
 * presets), processing status, elapsed time, and the thread that handled it — useful
 * for debugging multi-threaded pipelines.
 *
 * <p>Sealed with a {@link Status} enum so callers must explicitly handle all outcomes.
 */
public final class ProcessingResult {

    public enum Status { SUCCESS, FAILED, CACHED }

    private final DicomMetadata metadata;
    private final VisualizationHints hints;
    private final Status status;
    private final String errorMessage;
    private final long processingTimeMs;
    private final String processingThread;
    private final Instant processedAt;

    private ProcessingResult(Builder b) {
        this.metadata         = b.metadata;
        this.hints            = b.hints;
        this.status           = Objects.requireNonNull(b.status, "status");
        this.errorMessage     = b.errorMessage;
        this.processingTimeMs = b.processingTimeMs;
        this.processingThread = b.processingThread;
        this.processedAt      = b.processedAt != null ? b.processedAt : Instant.now();
    }

    public boolean isSuccess()  { return status == Status.SUCCESS || status == Status.CACHED; }
    public boolean isCached()   { return status == Status.CACHED; }
    public boolean isFailed()   { return status == Status.FAILED; }

    public DicomMetadata getMetadata()          { return metadata; }
    public VisualizationHints getHints()        { return hints; }
    public Status getStatus()                   { return status; }
    public String getErrorMessage()             { return errorMessage; }
    public long getProcessingTimeMs()           { return processingTimeMs; }
    public String getProcessingThread()         { return processingThread; }
    public Instant getProcessedAt()             { return processedAt; }

    @Override
    public String toString() {
        return "ProcessingResult{status=" + status +
               ", modality=" + (metadata != null ? metadata.getModality() : "N/A") +
               ", timeMs=" + processingTimeMs +
               ", thread='" + processingThread + '\'' + '}';
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private DicomMetadata metadata;
        private VisualizationHints hints;
        private Status status;
        private String errorMessage;
        private long processingTimeMs;
        private String processingThread;
        private Instant processedAt;

        public Builder metadata(DicomMetadata v)      { metadata = v; return this; }
        public Builder hints(VisualizationHints v)    { hints = v; return this; }
        public Builder status(Status v)               { status = v; return this; }
        public Builder errorMessage(String v)         { errorMessage = v; return this; }
        public Builder processingTimeMs(long v)       { processingTimeMs = v; return this; }
        public Builder processingThread(String v)     { processingThread = v; return this; }
        public Builder processedAt(Instant v)         { processedAt = v; return this; }

        public ProcessingResult build() { return new ProcessingResult(this); }
    }

    /**
     * Embedded value object holding modality-specific visualization presets.
     * In real GE systems these drive window/level (W/L) sliders in the viewer.
     */
    public record VisualizationHints(
            int windowCenter,
            int windowWidth,
            String colormap,
            String renderingPreset,
            boolean requiresMprReconstruction
    ) {
        /** Factory: derive sensible defaults from modality string. */
        public static VisualizationHints forModality(String modality) {
            return switch (modality.toUpperCase()) {
                case "CT"  -> new VisualizationHints(40,  400,  "grayscale", "CT_SOFT_TISSUE", true);
                case "MRI", "MR" -> new VisualizationHints(500, 1000, "grayscale", "MR_BRAIN",  true);
                case "PET" -> new VisualizationHints(0,   32767,"hot",       "PET_STANDARD",  false);
                case "CR", "DX" -> new VisualizationHints(2048, 4096, "grayscale", "XRAY_CHEST", false);
                case "US"  -> new VisualizationHints(128, 256,  "grayscale", "ULTRASOUND",    false);
                default    -> new VisualizationHints(128, 256,  "grayscale", "DEFAULT",       false);
            };
        }
    }
}
