package com.gehealthcare.imaging.parser;

import com.gehealthcare.imaging.model.DicomMetadata;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Strategy interface for parsing mock DICOM metadata from a file.
 *
 * <p>Follows the Open/Closed Principle: the processor depends on this abstraction,
 * so new file formats (XML, HL7, Protobuf) can be added without changing core logic.
 *
 * <p>Implementations must be thread-safe — the processor will call {@link #parse(Path)}
 * concurrently from multiple threads via an ExecutorService.
 */
public interface MetadataParser {

    /**
     * Parses the given file and returns a populated {@link DicomMetadata} object.
     *
     * @param filePath path to the metadata file (must exist and be readable)
     * @return parsed, validated metadata
     * @throws IOException              if the file cannot be read
     * @throws MetadataParseException   if the file content is invalid or missing required fields
     */
    DicomMetadata parse(Path filePath) throws IOException, MetadataParseException;

    /**
     * Returns true if this parser can handle the given file based on its extension or content.
     * Used by {@link ParserFactory} for auto-detection.
     */
    boolean supports(Path filePath);
}
