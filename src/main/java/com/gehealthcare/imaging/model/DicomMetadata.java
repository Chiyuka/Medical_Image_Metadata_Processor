package com.gehealthcare.imaging.model;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Immutable value object representing parsed DICOM metadata fields.
 *
 * <p>DICOM (Digital Imaging and Communications in Medicine) is the global standard
 * for medical imaging data. Real DICOM files contain binary headers with tags like
 * (0010,0020) for Patient ID. Here we model the key fields from a JSON/XML mock.
 *
 * <p>Uses the Builder pattern for safe, readable construction — especially important
 * when a domain object has many optional fields (common in medical records).
 */
public final class DicomMetadata {

    // --- Patient Module ---
    private final String patientId;
    private final String patientName;
    private final LocalDate patientBirthDate;
    private final String patientSex;

    // --- Study Module ---
    private final String studyInstanceUid;
    private final String studyDescription;
    private final LocalDate studyDate;
    private final String accessionNumber;

    // --- Series Module ---
    private final String seriesInstanceUid;
    private final String modality;       // CT, MRI, PET, X-Ray, etc.
    private final int seriesNumber;

    // --- Image Module ---
    private final int rows;
    private final int columns;
    private final double pixelSpacing;   // mm per pixel
    private final String transferSyntaxUid;

    // --- Processing origin ---
    private final String sourceFile;

    private DicomMetadata(Builder builder) {
        this.patientId          = requireNonBlank(builder.patientId, "patientId");
        this.patientName        = requireNonBlank(builder.patientName, "patientName");
        this.patientBirthDate   = builder.patientBirthDate;
        this.patientSex         = builder.patientSex;
        this.studyInstanceUid   = requireNonBlank(builder.studyInstanceUid, "studyInstanceUid");
        this.studyDescription   = builder.studyDescription;
        this.studyDate          = builder.studyDate;
        this.accessionNumber    = builder.accessionNumber;
        this.seriesInstanceUid  = builder.seriesInstanceUid;
        this.modality           = requireNonBlank(builder.modality, "modality");
        this.seriesNumber       = builder.seriesNumber;
        this.rows               = requirePositive(builder.rows, "rows");
        this.columns            = requirePositive(builder.columns, "columns");
        this.pixelSpacing       = builder.pixelSpacing;
        this.transferSyntaxUid  = builder.transferSyntaxUid;
        this.sourceFile         = builder.sourceFile;
    }

    // --- Validation helpers ---

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("DicomMetadata: '" + fieldName + "' must not be blank.");
        }
        return value;
    }

    private static int requirePositive(int value, String fieldName) {
        if (value <= 0) {
            throw new IllegalArgumentException("DicomMetadata: '" + fieldName + "' must be positive, got " + value);
        }
        return value;
    }

    // --- Computed properties ---

    /** Returns total pixel count for this image frame (rows × columns). */
    public long getTotalPixels() {
        return (long) rows * columns;
    }

    /** Returns the physical image width in millimetres. */
    public double getImageWidthMm() {
        return columns * pixelSpacing;
    }

    /** Returns the physical image height in millimetres. */
    public double getImageHeightMm() {
        return rows * pixelSpacing;
    }

    // --- Accessors ---

    public String getPatientId()          { return patientId; }
    public String getPatientName()        { return patientName; }
    public LocalDate getPatientBirthDate(){ return patientBirthDate; }
    public String getPatientSex()         { return patientSex; }
    public String getStudyInstanceUid()   { return studyInstanceUid; }
    public String getStudyDescription()   { return studyDescription; }
    public LocalDate getStudyDate()       { return studyDate; }
    public String getAccessionNumber()    { return accessionNumber; }
    public String getSeriesInstanceUid()  { return seriesInstanceUid; }
    public String getModality()           { return modality; }
    public int getSeriesNumber()          { return seriesNumber; }
    public int getRows()                  { return rows; }
    public int getColumns()               { return columns; }
    public double getPixelSpacing()       { return pixelSpacing; }
    public String getTransferSyntaxUid()  { return transferSyntaxUid; }
    public String getSourceFile()         { return sourceFile; }

    // --- equals / hashCode / toString ---

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DicomMetadata that)) return false;
        return Objects.equals(studyInstanceUid, that.studyInstanceUid)
                && Objects.equals(seriesInstanceUid, that.seriesInstanceUid)
                && Objects.equals(patientId, that.patientId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(studyInstanceUid, seriesInstanceUid, patientId);
    }

    @Override
    public String toString() {
        return "DicomMetadata{" +
               "patientId='" + patientId + '\'' +
               ", modality='" + modality + '\'' +
               ", studyInstanceUid='" + studyInstanceUid + '\'' +
               ", dimensions=" + rows + "x" + columns +
               ", source='" + sourceFile + '\'' +
               '}';
    }

    // --- Builder ---

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private String patientId;
        private String patientName;
        private LocalDate patientBirthDate;
        private String patientSex;
        private String studyInstanceUid;
        private String studyDescription;
        private LocalDate studyDate;
        private String accessionNumber;
        private String seriesInstanceUid;
        private String modality;
        private int seriesNumber;
        private int rows;
        private int columns;
        private double pixelSpacing = 1.0;
        private String transferSyntaxUid;
        private String sourceFile;

        private Builder() {}

        public Builder patientId(String v)          { patientId = v; return this; }
        public Builder patientName(String v)        { patientName = v; return this; }
        public Builder patientBirthDate(LocalDate v){ patientBirthDate = v; return this; }
        public Builder patientSex(String v)         { patientSex = v; return this; }
        public Builder studyInstanceUid(String v)   { studyInstanceUid = v; return this; }
        public Builder studyDescription(String v)   { studyDescription = v; return this; }
        public Builder studyDate(LocalDate v)       { studyDate = v; return this; }
        public Builder accessionNumber(String v)    { accessionNumber = v; return this; }
        public Builder seriesInstanceUid(String v)  { seriesInstanceUid = v; return this; }
        public Builder modality(String v)           { modality = v; return this; }
        public Builder seriesNumber(int v)          { seriesNumber = v; return this; }
        public Builder rows(int v)                  { rows = v; return this; }
        public Builder columns(int v)               { columns = v; return this; }
        public Builder pixelSpacing(double v)       { pixelSpacing = v; return this; }
        public Builder transferSyntaxUid(String v)  { transferSyntaxUid = v; return this; }
        public Builder sourceFile(String v)         { sourceFile = v; return this; }

        public DicomMetadata build() { return new DicomMetadata(this); }
    }
}
