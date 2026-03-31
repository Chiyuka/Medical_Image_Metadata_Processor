package com.gehealthcare.imaging.parser;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gehealthcare.imaging.model.DicomMetadata;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * Parses mock DICOM metadata from JSON files using Jackson.
 *
 * <p>Expected JSON structure mirrors real DICOM tag groups:
 * <pre>
 * {
 *   "patientModule":  { "patientId": "...", "patientName": "...", ... },
 *   "studyModule":    { "studyInstanceUid": "...", "modality": "CT", ... },
 *   "imageModule":    { "rows": 512, "columns": 512, "pixelSpacing": 0.68 }
 * }
 * </pre>
 *
 * <p>Thread-safe: Jackson's {@link ObjectMapper} is reused (it is thread-safe after
 * configuration) and no mutable state is held outside the {@link #parse} call stack.
 */
public class JsonMetadataParser implements MetadataParser {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private final ObjectMapper objectMapper;

    public JsonMetadataParser() {
        this.objectMapper = new ObjectMapper();
    }

    /** Package-private constructor for injecting a custom mapper in tests. */
    JsonMetadataParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean supports(Path filePath) {
        String name = filePath.getFileName().toString().toLowerCase();
        return name.endsWith(".json");
    }

    @Override
    public DicomMetadata parse(Path filePath) throws IOException, MetadataParseException {
        String fileName = filePath.getFileName().toString();
        JsonNode root;
        try {
            root = objectMapper.readTree(filePath.toFile());
        } catch (IOException e) {
            throw new IOException("Cannot read file: " + filePath, e);
        }

        JsonNode patient = getRequiredNode(root, "patientModule", fileName);
        JsonNode study   = getRequiredNode(root, "studyModule",   fileName);
        JsonNode image   = getRequiredNode(root, "imageModule",   fileName);

        try {
            return DicomMetadata.builder()
                    // Patient module
                    .patientId(requireText(patient, "patientId", fileName))
                    .patientName(requireText(patient, "patientName", fileName))
                    .patientBirthDate(parseDate(patient, "patientBirthDate", fileName))
                    .patientSex(optionalText(patient, "patientSex", "U"))
                    // Study module
                    .studyInstanceUid(requireText(study, "studyInstanceUid", fileName))
                    .studyDescription(optionalText(study, "studyDescription", ""))
                    .studyDate(parseDate(study, "studyDate", fileName))
                    .accessionNumber(optionalText(study, "accessionNumber", ""))
                    .modality(requireText(study, "modality", fileName))
                    .seriesInstanceUid(optionalText(study, "seriesInstanceUid", ""))
                    .seriesNumber(optionalInt(study, "seriesNumber", 1))
                    // Image module
                    .rows(requirePositiveInt(image, "rows", fileName))
                    .columns(requirePositiveInt(image, "columns", fileName))
                    .pixelSpacing(optionalDouble(image, "pixelSpacing", 1.0))
                    .transferSyntaxUid(optionalText(image, "transferSyntaxUid", "1.2.840.10008.1.2.1"))
                    .sourceFile(fileName)
                    .build();

        } catch (IllegalArgumentException e) {
            throw new MetadataParseException("Validation failed: " + e.getMessage(), fileName, e);
        }
    }

    // --- Private helpers ---

    private JsonNode getRequiredNode(JsonNode root, String field, String file)
            throws MetadataParseException {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            throw new MetadataParseException("Missing required module: '" + field + "'", file);
        }
        return node;
    }

    private String requireText(JsonNode node, String field, String file)
            throws MetadataParseException {
        JsonNode f = node.get(field);
        if (f == null || f.isNull() || f.asText().isBlank()) {
            throw new MetadataParseException("Missing required field: '" + field + "'", file);
        }
        return f.asText().trim();
    }

    private String optionalText(JsonNode node, String field, String defaultValue) {
        JsonNode f = node.get(field);
        return (f == null || f.isNull()) ? defaultValue : f.asText().trim();
    }

    private int requirePositiveInt(JsonNode node, String field, String file)
            throws MetadataParseException {
        JsonNode f = node.get(field);
        if (f == null || f.isNull()) {
            throw new MetadataParseException("Missing required field: '" + field + "'", file);
        }
        int val = f.asInt();
        if (val <= 0) {
            throw new MetadataParseException("Field '" + field + "' must be positive, got " + val, file);
        }
        return val;
    }

    private int optionalInt(JsonNode node, String field, int defaultValue) {
        JsonNode f = node.get(field);
        return (f == null || f.isNull()) ? defaultValue : f.asInt(defaultValue);
    }

    private double optionalDouble(JsonNode node, String field, double defaultValue) {
        JsonNode f = node.get(field);
        return (f == null || f.isNull()) ? defaultValue : f.asDouble(defaultValue);
    }

    private LocalDate parseDate(JsonNode node, String field, String file)
            throws MetadataParseException {
        JsonNode f = node.get(field);
        if (f == null || f.isNull() || f.asText().isBlank()) return null;
        try {
            return LocalDate.parse(f.asText().trim(), DATE_FMT);
        } catch (DateTimeParseException e) {
            throw new MetadataParseException(
                    "Invalid date format for '" + field + "': expected yyyyMMdd, got '" + f.asText() + "'",
                    file, e);
        }
    }
}
